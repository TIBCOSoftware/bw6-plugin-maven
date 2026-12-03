package com.tibco.bw.maven.plugin.test.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.xml.bind.JAXBContext;
import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.tibco.bw.maven.plugin.test.dto.AssertionResultDTO;
import com.tibco.bw.maven.plugin.test.dto.CompleteReportDTO;
import com.tibco.bw.maven.plugin.test.dto.ModuleInfoDTO;
import com.tibco.bw.maven.plugin.test.dto.TestCaseResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSetResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSuiteResultDTO;
import com.tibco.bw.maven.plugin.test.rest.GeneratejunitReport;

/**
 * Tests for AMBW-60033 : {@code generatedJunitReport.xml} names one test case per check, shows the expected and
 * actual values of a failed check, reports skipped assertions and process faults, counts the test cases it writes,
 * escapes every value and keeps the names of earlier releases for results of older BW runtimes.
 */
public class JUnitReportWriterTest {

	private static final String PROCESS = "com.example.order.OrderProcess";

	private static final Set<String> JDT_ELEMENTS = new HashSet<>(Arrays.asList("testsuites", "testsuite", "properties",
			"property", "testcase", "failure", "error", "skipped", "system-out", "system-err"));

	@Test
	public void checksOfAssertionItemsAreNamedByLabelAndCheck() throws Exception {
		TestCaseResultDTO testCase = testCase("/OrderService/Tests/OrderProcessTest.bwt");
		testCase.setActivityAssertions(4);
		add(testCase, legacy("LogOrder", "passed"));
		add(testCase, check("MapOrder", "passed", 1, 1, 1, "order fields", "orderId"));
		AssertionResultDTO currency = check("MapOrder", "failed", 2, 1, 2, "order fields", "currency");
		currency.setExpected("USD");
		currency.setActual("EUR");
		currency.setDirection("output");
		currency.setInstanceId("bw0a10e");
		currency.setMessage("BX-200006: Assertion error @MapOrder");
		add(testCase, currency);
		add(testCase, check("MapOrder", "passed", 3, 1, 3, "order fields", "status"));
		// a single-check item gets check="1" in the composite, but no check token in its name
		add(testCase, check("MapOrder", "passed", 4, 2, 1, "matches gold", null));
		add(testCase, check("CallPricing", "passed", 1, 1, 1, null, null));
		add(testCase, check("CallPricing", "passed", 2, 2, 1, "response", "price"));
		add(testCase, check("CallPricing", "passed", 3, 2, 2, "response", "currency"));

		Document report = parse(write(testCase));
		List<String> names = names(report);
		assertEquals(Arrays.asList("LogOrder", "MapOrder [order fields] [orderId]", "MapOrder [order fields] [currency]",
				"MapOrder [order fields] [status]", "MapOrder [matches gold]", "CallPricing [#1]",
				"CallPricing [response] [price]", "CallPricing [response] [currency]"), names);

		Element failure = (Element) report.getElementsByTagName("failure").item(0);
		assertEquals("currency: expected 'USD' but was 'EUR'", failure.getAttribute("message"));
		assertEquals("Primitive", failure.getAttribute("type"));
		String body = failure.getTextContent();
		assertTrue(body.contains("Activity : MapOrder (process " + PROCESS + ")"), body);
		assertTrue(body.contains("Assertion: order fields (assertion 1 of 2, output, Primitive)"), body);
		assertTrue(body.contains("Check    : currency (check 2 of 3)"), body);
		assertTrue(body.contains("Expected : USD"), body);
		assertTrue(body.contains("Actual   : EUR"), body);
		assertTrue(body.contains("Test file: /OrderService/Tests/OrderProcessTest.bwt"), body);
		assertTrue(body.contains("Job      : bw0a10e"), body);
		assertTrue(body.contains("Message  : BX-200006: Assertion error @MapOrder"), body);

		Element suite = (Element) report.getElementsByTagName("testsuite").item(0);
		assertEquals("OrderProcess", suite.getAttribute("name"));
		assertEquals("com.example.order", suite.getAttribute("package"));
		assertEquals("8", suite.getAttribute("tests"));
		assertEquals("1", suite.getAttribute("failures"));
		assertEquals("1", suite.getAttribute("failure"));
		assertEquals("0", suite.getAttribute("errors"));
		assertEquals("0", suite.getAttribute("skipped"));
		assertEquals(PROCESS, ((Element) report.getElementsByTagName("testcase").item(0)).getAttribute("classname"));
		assertEquals("4", property(report, "bw.activityAssertions"));
		assertEquals("/OrderService/Tests/OrderProcessTest.bwt", property(report, "bw.testFile"));
	}

	@Test
	public void repeatedExecutionsAreNamedByTheirIterationWhateverTheOrder() throws Exception {
		TestCaseResultDTO testCase = testCase("/Mod/Tests/Loop.bwt#smallOrder");
		// a parallel loop: the executions complete out of order
		add(testCase, execution("LogItem", "passed", 1, "3"));
		AssertionResultDTO second = execution("LogItem", "failed", 2, "1");
		second.setCheckName("msgCode");
		second.setExpected("ITEM_OK");
		second.setActual("ITEM_BACKORDER");
		add(testCase, second);
		add(testCase, execution("LogItem", "passed", 3, "2"));

		Document report = parse(write(testCase));
		assertEquals(Arrays.asList("LogItem[smallOrder] [iteration 3]", "LogItem[smallOrder]", "LogItem[smallOrder] [iteration 2]"),
				names(report));
		Element failure = (Element) report.getElementsByTagName("failure").item(0);
		// the first iteration keeps the bare name, so its message has no iteration
		assertEquals("msgCode: expected 'ITEM_OK' but was 'ITEM_BACKORDER'", failure.getAttribute("message"));
		assertTrue(failure.getTextContent().contains("Iteration: 1"), failure.getTextContent());
		assertTrue(failure.getTextContent().contains("Input row: smallOrder (/Mod/Tests/Loop.bwt)"), failure.getTextContent());
		assertEquals("smallOrder", property(report, "bw.inputRows"));
	}

	@Test
	public void resultsOfAnOlderRuntimeKeepTheirNames() throws Exception {
		TestCaseResultDTO testCase = testCase("/Mod/Tests/Order.bwt#row-1");
		add(testCase, legacy("LogOrder", "passed"));
		AssertionResultDTO mapper = legacy("Mapper", "failed");
		mapper.setCheckIndex(2);
		mapper.setMessage("Check 2 failed");
		add(testCase, mapper);
		// a loop reported by an older runtime: same name, no iteration information
		add(testCase, legacy("LogItem", "passed"));
		add(testCase, legacy("LogItem", "passed"));
		testCase.setAssertions(3);
		testCase.setAssertionsRun(3);
		testCase.setAssertionFailure(1);

		Document report = parse(write(testCase));
		assertEquals(Arrays.asList("LogOrder[row-1]", "Mapper [check 2][row-1]", "LogItem[row-1]", "LogItem[row-1] [iteration 2]"),
				names(report));
		assertEquals("Check 2 failed", ((Element) report.getElementsByTagName("failure").item(0)).getAttribute("message"));
		assertNull(property(report, "bw.activityAssertions"));
	}

	@Test
	public void runnerErrorProcessFaultAndSkippedAssertionsAreTestCases() throws Exception {
		TestCaseResultDTO runnerError = testCase("/Mod/Tests/Broken.bwt");
		runnerError.setProcessFailures(1);
		AssertionResultDTO na = legacy("N/A", "failed");
		na.setInstanceId("N/A");
		na.setMessage("Failed to find process definition");
		add(runnerError, na);

		TestCaseResultDTO faulted = testCase("/Mod/Tests/Faulted.bwt");
		faulted.setProcessFailures(1);
		add(faulted, legacy("LogOrder", "passed"));
		AssertionResultDTO notExecuted = legacy("SendMail", "skipped");
		notExecuted.setErrorType("NOT_EXECUTED");
		add(faulted, notExecuted);
		AssertionResultDTO notFound = legacy("Gone", "skipped");
		notFound.setErrorType("NOT_FOUND");
		notFound.setLocation("4f1c-xpdl");
		add(faulted, notFound);

		TestCaseResultDTO timedOut = testCase("/Mod/Tests/Slow.bwt");
		timedOut.setProcessFailures(1);
		AssertionResultDTO timeout = legacy("N/A", "failed");
		timeout.setErrorType("TIMEOUT");
		timeout.setMessage("process did not complete within 20 s");
		add(timedOut, timeout);

		Document report = parse(write(runnerError, faulted, timedOut));
		assertEquals(Arrays.asList("N/A", "LogOrder", "SendMail", "Gone", "(process fault)", "N/A [dup 2]"), names(report));

		NodeList errors = report.getElementsByTagName("error");
		assertEquals(3, errors.getLength());
		assertEquals("processFailures", ((Element) errors.item(0)).getAttribute("type"));
		assertEquals("Failed to find process definition", ((Element) errors.item(0)).getAttribute("message"));
		assertEquals("ProcessFault", ((Element) errors.item(1)).getAttribute("type"));
		assertEquals("TIMEOUT", ((Element) errors.item(2)).getAttribute("type"));
		assertTrue(((Element) errors.item(2)).getAttribute("message").contains("process did not complete within 20 s"));

		NodeList skipped = report.getElementsByTagName("skipped");
		assertEquals(2, skipped.getLength());
		assertEquals("activity not executed", ((Element) skipped.item(0)).getAttribute("message"));
		assertTrue(skipped.item(0).getTextContent().startsWith("SendMail did not run"), skipped.item(0).getTextContent());
		assertEquals("activity not found", ((Element) skipped.item(1)).getAttribute("message"));
		assertTrue(skipped.item(1).getTextContent().contains("(activity id 4f1c-xpdl)"), skipped.item(1).getTextContent());

		Element suite = (Element) report.getElementsByTagName("testsuite").item(0);
		assertEquals("6", suite.getAttribute("tests"));
		assertEquals("0", suite.getAttribute("failures"));
		assertEquals("3", suite.getAttribute("errors"));
		assertEquals("2", suite.getAttribute("skipped"));
	}

	@Test
	public void valuesAreEscapedAndTheFileIsUtf8(@TempDir Path dir) throws Exception {
		TestCaseResultDTO testCase = testCase("/Mod/Tests/Odd & \"Name\".bwt#Größe <1>");
		testCase.setDurationMs(2314);
		AssertionResultDTO row = check("Map<Order>", "failed", 1, 1, 1, "prices & \"tax\" [v2]", "Größe");
		row.setExpected("Smith & Sons");
		// U+0001 cannot be written in XML 1.0 and becomes U+FFFD
		row.setActual("Müller \"Jr\" <x>\u0001");
		add(testCase, row);
		add(testCase, check("Map<Order>", "passed", 2, 1, 2, "prices & \"tax\" [v2]", "other"));
		add(testCase, check("Map<Order>", "passed", 3, 2, 1, "second", null));

		File file = dir.resolve("generatedJunitReport.xml").toFile();
		Locale defaultLocale = Locale.getDefault();
		Locale.setDefault(Locale.GERMANY);
		try {
			writer().write(report(testCase), file);
		} finally {
			Locale.setDefault(defaultLocale);
		}
		byte[] bytes = Files.readAllBytes(file.toPath());
		Document document = parse(bytes);
		assertEquals("Map<Order> [prices & \"tax\" (v2)] [Größe][Größe <1>]", names(document).get(0));
		Element failure = (Element) document.getElementsByTagName("failure").item(0);
		assertEquals("Größe: expected 'Smith & Sons' but was 'Müller \"Jr\" <x>�'", failure.getAttribute("message"));
		assertTrue(failure.getTextContent().contains("Actual   : Müller \"Jr\" <x>�"), failure.getTextContent());
		// Locale.ROOT : no decimal comma under a German default locale
		assertEquals("2.314", ((Element) document.getElementsByTagName("testsuite").item(0)).getAttribute("time"));
		assertTrue(new String(bytes, StandardCharsets.UTF_8).contains("Größe"));
	}

	@Test
	public void sameNamesInOneSuiteAreMadeUnique() throws Exception {
		TestCaseResultDTO first = testCase("/Mod/Tests/A.bwt");
		add(first, legacy("Log", "passed"));
		TestCaseResultDTO second = testCase("/Mod/Tests/B.bwt");
		add(second, legacy("Log", "passed"));
		TestCaseResultDTO third = testCase("/Mod/Tests/C.bwt");
		add(third, legacy("Log", "passed"));

		Document report = parse(write(first, second, third));
		assertEquals(Arrays.asList("Log", "Log [dup 2]", "Log [dup 3]"), names(report));
		assertEquals("/Mod/Tests/A.bwt, /Mod/Tests/B.bwt, /Mod/Tests/C.bwt", property(report, "bw.testFile"));
	}

	@Test
	public void onlyElementsTheStudioJUnitViewKnowsAreWritten() throws Exception {
		TestCaseResultDTO testCase = testCase("/Mod/Tests/Order.bwt");
		testCase.setStartTime("2026-11-30T10:15:30");
		testCase.setDurationMs(1500);
		testCase.setProcessFailures(1);
		add(testCase, legacy("LogOrder", "passed"));
		AssertionResultDTO failed = legacy("BuildResponse", "failed");
		failed.setAssertionMode("Activity");
		failed.setGoldInput("<Order><status>ACCEPTED</status></Order>");
		failed.setActivityOutput("<Order><status>REJECTED</status></Order>");
		add(testCase, failed);
		AssertionResultDTO skipped = legacy("SendMail", "skipped");
		add(testCase, skipped);

		String xml = write(testCase);
		assertFalse(xml.contains("<!DOCTYPE"), xml);
		Document report = parse(xml);
		NodeList all = report.getElementsByTagName("*");
		for (int i = 0; i < all.getLength(); i++) {
			assertTrue(JDT_ELEMENTS.contains(all.item(i).getNodeName()), all.item(i).getNodeName());
		}
		Element suite = (Element) report.getElementsByTagName("testsuite").item(0);
		assertEquals("2026-11-30T10:15:30", suite.getAttribute("timestamp"));
		assertEquals("1.500", suite.getAttribute("time"));
		assertEquals("build-host", suite.getAttribute("hostname"));
		assertEquals("0", suite.getAttribute("id"));
		assertEquals("Mod 1.0.0", property(report, "bw.module"));
		assertEquals("9.9.9", property(report, "bw6-maven-plugin.version"));

		Element failure = (Element) report.getElementsByTagName("failure").item(0);
		assertEquals("Activity", failure.getAttribute("type"));
		assertTrue(failure.getAttribute("message").startsWith("output differs from the expected output: "), failure.getAttribute("message"));
		assertTrue(failure.getAttribute("message").contains("expected 'ACCEPTED' but was 'REJECTED'"), failure.getAttribute("message"));
		assertTrue(failure.getTextContent().contains("Mismatch : "), failure.getTextContent());

		String systemOut = report.getElementsByTagName("system-out").item(0).getTextContent();
		assertEquals("/Mod/Tests/Order.bwt: 2 results (1 passed, 1 failed), 1 error, 1 not executed, 1 process failure", systemOut);
	}

	@Test
	public void bwTestReportFileIsConvertedWithTheSameRules(@TempDir Path dir) throws Exception {
		TestCaseResultDTO testCase = testCase("/Mod/Tests/Order.bwt");
		AssertionResultDTO row = check("MapOrder", "failed", 1, 0, 1, null, "a & b");
		row.setExpected("1");
		row.setActual("2");
		add(testCase, row);
		add(testCase, check("MapOrder", "passed", 2, 0, 2, null, "c"));
		File bwtestreport = dir.resolve("bwtestreport.xml").toFile();
		JAXBContext.newInstance(CompleteReportDTO.class).createMarshaller().marshal(report(testCase), bwtestreport);
		File junit = dir.resolve("generatedJunitReport.xml").toFile();

		new GeneratejunitReport().genereateReport(bwtestreport.getPath(), junit.getPath());

		Document document = parse(Files.readAllBytes(junit.toPath()));
		assertEquals(Arrays.asList("MapOrder [a & b]", "MapOrder [c]"), names(document));
		assertEquals("a & b: expected '1' but was '2'", ((Element) document.getElementsByTagName("failure").item(0)).getAttribute("message"));
	}

	// ---------------------------------------------------------------- helpers

	private static JUnitReportWriter writer() {
		JUnitReportWriter writer = new JUnitReportWriter();
		writer.setHostname("build-host");
		writer.setDefaultTimestamp("2026-12-01T08:00:00");
		writer.setPluginVersion("9.9.9");
		return writer;
	}

	private static String write(TestCaseResultDTO... testCases) throws Exception {
		StringWriter out = new StringWriter();
		writer().write(report(testCases), out);
		return out.toString();
	}

	@SuppressWarnings("unchecked")
	private static CompleteReportDTO report(TestCaseResultDTO... testCases) {
		TestSetResultDTO testSet = new TestSetResultDTO();
		testSet.setProcessName(PROCESS);
		testSet.setPackageName("com.example.order");
		testSet.getTestCaseResult().addAll(Arrays.asList(testCases));
		ModuleInfoDTO module = new ModuleInfoDTO();
		module.setModuleName("Mod");
		module.setModuleVersion("1.0.0");
		TestSuiteResultDTO suite = new TestSuiteResultDTO();
		suite.setModuleInfo(module);
		suite.getTestSetResult().add(testSet);
		CompleteReportDTO report = new CompleteReportDTO();
		report.getModuleResult().add(suite);
		return report;
	}

	private static Document parse(String xml) throws Exception {
		return parse(xml.getBytes(StandardCharsets.UTF_8));
	}

	private static Document parse(byte[] xml) throws Exception {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
		return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
	}

	private static List<String> names(Document report) {
		List<String> names = new ArrayList<>();
		NodeList testCases = report.getElementsByTagName("testcase");
		for (int i = 0; i < testCases.getLength(); i++) {
			names.add(((Element) testCases.item(i)).getAttribute("name"));
		}
		return names;
	}

	private static String property(Document report, String name) {
		NodeList properties = report.getElementsByTagName("property");
		for (int i = 0; i < properties.getLength(); i++) {
			Element property = (Element) properties.item(i);
			if (name.equals(property.getAttribute("name"))) {
				return property.getAttribute("value");
			}
		}
		return null;
	}

	private static TestCaseResultDTO testCase(String file) {
		TestCaseResultDTO testCase = new TestCaseResultDTO();
		testCase.setTestCaseFile(file);
		return testCase;
	}

	@SuppressWarnings("unchecked")
	private static void add(TestCaseResultDTO testCase, AssertionResultDTO row) {
		testCase.getAssertionResult().add(row);
	}

	private static AssertionResultDTO legacy(String activity, String status) {
		AssertionResultDTO row = new AssertionResultDTO();
		row.setActivityName(activity);
		row.setAssertionStatus(status);
		row.setAssertionMode("Primitive");
		row.setMessage("failed".equals(status) ? "BX-200006: Assertion error @" + activity : "");
		row.setActivityOutput("");
		return row;
	}

	private static AssertionResultDTO check(String activity, String status, int checkIndex, int assertionIndex,
			int assertionCheckIndex, String label, String checkName) {
		AssertionResultDTO row = legacy(activity, status);
		row.setCheckIndex(checkIndex);
		row.setAssertionIndex(assertionIndex);
		row.setAssertionCheckIndex(assertionCheckIndex);
		row.setAssertionLabel(label);
		row.setCheckName(checkName);
		row.setExecutionIndex(1);
		return row;
	}

	private static AssertionResultDTO execution(String activity, String status, int executionIndex, String iteration) {
		AssertionResultDTO row = legacy(activity, status);
		row.setExecutionIndex(executionIndex);
		row.setIteration(iteration);
		return row;
	}
}
