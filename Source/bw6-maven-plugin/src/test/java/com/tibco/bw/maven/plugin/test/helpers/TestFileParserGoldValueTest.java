package com.tibco.bw.maven.plugin.test.helpers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.maven.plugin.logging.SystemStreamLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.tibco.bw.maven.plugin.test.dto.AssertionDTO;
import com.tibco.bw.maven.plugin.test.dto.TestCaseDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSetDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSuiteDTO;

/**
 * Tests for AMBW-60033 : the gold value that the failure details show as the expected value of a Primitive
 * assertion is a literal (never an XPath expression), a test that cannot be read does not switch the failure
 * details off for the rest of the build, and a Gold file assertion item inside a combined assertion gets its gold
 * path resolved.
 */
public class TestFileParserGoldValueTest
{
	@TempDir
	Path baseDir;

	private TestFileParser parser;

	@BeforeEach
	public void setUp()
	{
		BWTestConfig.INSTANCE.setLogger(new SystemStreamLog());
		BWTestConfig.INSTANCE.setTestSuiteName(null);
		parser = TestFileParser.INSTANCE;
		parser.disableMocking = false;
		parser.disableAssertions = false;
		parser.showFailureDetails = true;
	}

	@AfterEach
	public void tearDown()
	{
		parser.showFailureDetails = false;
	}

	@Test
	public void literalGoldValueIsKept() throws Exception
	{
		AssertionDTO assertion = parse(primitive("$Mapper1/ns:Title='My Life and Times1'"));
		assertEquals("<ns:Title>My Life and Times1</ns:Title>", assertion.getGoldInput());
		assertEquals("<ns:Title>", assertion.getStartElementNameTag());
		assertEquals("</ns:Title>", assertion.getEndElementNameTag());
	}

	@Test
	public void xpathGoldValueIsNotShown() throws Exception
	{
		AssertionDTO assertion = parse(primitive("$Mapper/name=$Start/name"));
		assertEquals("<name>n/a</name>", assertion.getGoldInput());
	}

	@Test
	public void goldValueWithAnApostropheIsRead() throws Exception
	{
		// the serializer quotes such a literal with &quot; (AMBW-60212); it used to make the whole file fail
		AssertionDTO assertion = parse(primitive("$Mapper/name=&quot;It's&quot;"));
		assertEquals("<name>It's</name>", assertion.getGoldInput());
	}

	@Test
	public void booleanGoldValueIsShownAsTrueOrFalse() throws Exception
	{
		assertEquals("<flag>true</flag>", parse(primitive("$Mapper/flag=xsd:boolean(1)")).getGoldInput());
	}

	@Test
	public void testWithoutComparisonKeepsTheFailureDetailsOn() throws Exception
	{
		AssertionDTO assertion = parse(primitive("string-length($Mapper/name)"));
		assertNull(assertion.getGoldInput());
		assertTrue(parser.getshowFailureDetails());
	}

	@Test
	public void goldFileItemOfACombinedAssertionHasItsGoldPathResolved() throws Exception
	{
		File gold = new File(baseDir.toFile(), "Gold/expected.xml");
		gold.getParentFile().mkdirs();
		Files.write(gold.toPath(), "<Order><status>ACCEPTED</status></Order>".getBytes(StandardCharsets.UTF_8));
		String composite = "<xsl:stylesheet xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\" version=\"2.0\">"
				+ "<xsl:template match=\"/\"><xsl:call-template name=\"bwt-a1\"/><xsl:call-template name=\"bwt-a2\"/></xsl:template>"
				+ "<xsl:template name=\"bwt-a1\"><xsl:choose><xsl:when test=\"$MapOrder/orderId=1001\"><result assertion=\"1\" check=\"1\" status=\"passed\"/></xsl:when>"
				+ "<xsl:otherwise><result assertion=\"1\" check=\"1\" status=\"failed\"/></xsl:otherwise></xsl:choose></xsl:template>"
				+ "<xsl:template name=\"bwt-a2\"><xsl:variable name=\"AssertType\" as=\"item()*\"><Activity-Assertion><xsl:copy-of select=\"doc('file:///Gold/expected.xml')\"/></Activity-Assertion></xsl:variable>"
				+ "<xsl:choose><xsl:when test=\"deep-equal($activityTestInput,$AssertType)\"><result assertion=\"2\" status=\"passed\"/></xsl:when>"
				+ "<xsl:otherwise><result assertion=\"2\" status=\"failed\"/></xsl:otherwise></xsl:choose></xsl:template></xsl:stylesheet>";
		String items = "<AssertionItem Label=\"order fields\"><OriginalExpression/></AssertionItem>"
				+ "<AssertionItem Label=\"matches gold\" assertionType=\"Activity\" goldOutputFromFile=\"true\"><OriginalExpression/></AssertionItem>";

		AssertionDTO assertion = parse(bwt(composite, items));

		assertEquals("ActivityWithGoldFile", assertion.getAssertionMode());
		String resolved = baseDir.toString().replace("\\", "/") + "/Gold/expected.xml";
		assertTrue(assertion.getExpression().contains("doc('file:///" + resolved + "')"), assertion.getExpression());
		assertEquals("<Order><status>ACCEPTED</status></Order>", assertion.getGoldInput());
	}

	private AssertionDTO parse(String bwtContents) throws Exception
	{
		TestSuiteDTO suite = new TestSuiteDTO();
		parser.collectAssertions(bwtContents, suite, baseDir.toString());
		@SuppressWarnings("unchecked")
		List<TestSetDTO> sets = suite.getTestSetList();
		TestCaseDTO testCase = (TestCaseDTO) sets.get(0).getTestCaseList().get(0);
		return (AssertionDTO) testCase.getAssertionList().get(0);
	}

	/** A Primitive assertion whose runtime stylesheet compares with the given (XML-escaped) test. */
	private static String primitive(String test)
	{
		return bwt("<xsl:stylesheet xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\" version=\"2.0\"><xsl:template match=\"/\">"
				+ "<xsl:choose><xsl:when test=\"" + test + "\"><result status=\"passed\" message=\"Assertion passed.\"/></xsl:when>"
				+ "<xsl:otherwise><result status=\"failed\" message=\"Assertion failed.\"/></xsl:otherwise></xsl:choose>"
				+ "</xsl:template></xsl:stylesheet>", "");
	}

	private static String bwt(String expression, String items)
	{
		return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
				+ "<emulation:EmulationData xmlns:emulation=\"http:///emulation.ecore\" location=\"/Mod/Tests/Order.bwt\">"
				+ "<ProcessNode Id=\"mod.Order\" Name=\"Order\" moduleName=\"Mod\">"
				+ "<Assertion Id=\"map-xpdl\" Name=\"Mapper\">"
				+ "<Lang>urn:oasis:names:tc:wsbpel:2.0:sublang:xslt1.0</Lang>"
				+ "<Expression>" + escape(expression) + "</Expression>"
				+ items
				+ "</Assertion>"
				+ "<Operation Name=\"callProcess\"/>"
				+ "</ProcessNode>"
				+ "</emulation:EmulationData>";
	}

	private static String escape(String text)
	{
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
