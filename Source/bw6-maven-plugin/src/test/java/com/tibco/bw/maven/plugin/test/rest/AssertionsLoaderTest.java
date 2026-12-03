package com.tibco.bw.maven.plugin.test.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.apache.maven.plugin.logging.SystemStreamLog;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.tibco.bw.maven.plugin.test.dto.TestSetDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSuiteDTO;
import com.tibco.bw.maven.plugin.test.helpers.BWTestConfig;
import com.tibco.bw.maven.plugin.test.helpers.TestFileParser;

/**
 * Tests for AMBW-60033 : a test file that cannot be read is no longer skipped silently; it is kept as a test
 * error that names the file and the process it tests, while the other test files of the module still run.
 */
public class AssertionsLoaderTest
{
	@TempDir
	Path moduleDir;

	private MavenProject project;

	@BeforeEach
	public void setUp()
	{
		BWTestConfig.INSTANCE.setLogger(new SystemStreamLog());
		BWTestConfig.INSTANCE.setTestSuiteName(null);
		TestFileParser.INSTANCE.setdisbleMocking(false);
		TestFileParser.INSTANCE.setdisbleAssertions(false);
		TestFileParser.INSTANCE.setshowFailureDetails(false);
		project = new MavenProject();
		project.setFile(new File(moduleDir.toFile(), "pom.xml"));
	}

	@Test
	public void unreadableTestFileIsReportedAndTheOthersStillRun() throws Exception
	{
		File good = write("Good.bwt", bwt("/Mod/Tests/Good.bwt", "mod.Good", "<Expression>&lt;xsl:stylesheet/&gt;</Expression>"));
		// no Expression: "Invalid Activity Assertion Configuration"
		File invalid = write("Invalid.bwt", bwt("/Mod/Tests/Invalid.bwt", "mod.Invalid", "<Expression/>"));
		File malformed = write("Malformed.bwt", "<emulation:EmulationData xmlns:emulation=\"http:///emulation.ecore\" location=\"/Mod/Tests/Malformed.bwt\">"
				+ "<ProcessNode Id=\"mod.Malformed\" Name=\"Malformed\" moduleName=\"Mod\"><Assertion>");
		BWTestConfig.INSTANCE.setTestCasesList(project, Arrays.asList(good, invalid, malformed));

		AssertionsLoader loader = new AssertionsLoader(project);
		TestSuiteDTO suite = loader.loadAssertions();

		@SuppressWarnings("unchecked")
		List<TestSetDTO> sets = suite.getTestSetList();
		assertTrue(sets.stream().anyMatch(set -> "mod.Good".equals(set.getProcessName()) && set.getTestCaseList().size() == 1));

		List<AssertionsLoader.TestFileError> errors = loader.getTestFileErrors();
		assertEquals(2, errors.size());
		assertEquals(invalid, errors.get(0).getFile());
		assertEquals("/Mod/Tests/Invalid.bwt", errors.get(0).getLocation());
		assertEquals("mod.Invalid", errors.get(0).getProcessName());
		assertTrue(errors.get(0).getMessage().contains("Invalid Activity Assertion Configuration"), errors.get(0).getMessage());
		assertEquals("/Mod/Tests/Malformed.bwt", errors.get(1).getLocation());
		assertEquals("mod.Malformed", errors.get(1).getProcessName());
		assertFalse(errors.get(1).getMessage().isEmpty());
	}

	private File write(String name, String contents) throws Exception
	{
		File file = new File(moduleDir.toFile(), "Tests/" + name);
		file.getParentFile().mkdirs();
		Files.write(file.toPath(), contents.getBytes(StandardCharsets.UTF_8));
		return file;
	}

	private static String bwt(String location, String process, String expression)
	{
		return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
				+ "<emulation:EmulationData xmlns:emulation=\"http:///emulation.ecore\" location=\"" + location + "\">"
				+ "<ProcessNode Id=\"" + process + "\" Name=\"P\" moduleName=\"Mod\">"
				+ "<Assertion Id=\"a-xpdl\" Name=\"Mapper\"><Lang>urn:oasis:names:tc:wsbpel:2.0:sublang:xslt1.0</Lang>"
				+ expression + "</Assertion>"
				+ "<Operation Name=\"callProcess\"/>"
				+ "</ProcessNode></emulation:EmulationData>";
	}
}
