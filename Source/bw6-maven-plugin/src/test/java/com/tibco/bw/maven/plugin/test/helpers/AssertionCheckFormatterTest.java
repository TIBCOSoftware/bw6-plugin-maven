package com.tibco.bw.maven.plugin.test.helpers;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.xml.bind.JAXBContext;
import javax.xml.bind.Marshaller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.tibco.bw.maven.plugin.test.dto.AssertionResultDTO;
import com.tibco.bw.maven.plugin.test.dto.CompleteReportDTO;
import com.tibco.bw.maven.plugin.test.dto.TestCaseResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSetResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSuiteResultDTO;
import com.tibco.bw.maven.plugin.test.rest.GeneratejunitReport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for AMBW-55154 : an activity assertion with several checks is reported by the
 * runtime as one assertionResult per check (checkIndex greater than 0), and the test
 * case carries the number of activity assertions. Older runtimes send neither field,
 * so everything must print exactly as before for them.
 */
public class AssertionCheckFormatterTest {

	@Test
	public void totalAssertionSuffixShowsChecksPerActivityAssertion() {
		assertEquals(" (3 checks in 1 activity assertion)", AssertionCheckFormatter.assertionCountSuffix(3, 1));
		assertEquals(" (5 checks in 2 activity assertions)", AssertionCheckFormatter.assertionCountSuffix(5, 2));
	}

	@Test
	public void totalAssertionSuffixIsEmptyForOlderRuntimesAndSingleChecks() {
		// older runtime : activityAssertions not sent
		assertEquals("", AssertionCheckFormatter.assertionCountSuffix(3, 0));
		// every activity assertion is a single check : nothing to add
		assertEquals("", AssertionCheckFormatter.assertionCountSuffix(2, 2));
	}

	@Test
	public void summaryTotalFallsBackOnceATestCaseDidNotReportActivityAssertions() {
		int total = 0;
		total = AssertionCheckFormatter.sumActivityAssertions(total, 1);
		total = AssertionCheckFormatter.sumActivityAssertions(total, 2);
		assertEquals(3, total);
		total = AssertionCheckFormatter.sumActivityAssertions(total, 0);
		assertEquals(-1, total);
		total = AssertionCheckFormatter.sumActivityAssertions(total, 4);
		assertEquals(-1, total);
		assertEquals("", AssertionCheckFormatter.assertionCountSuffix(7, total));
	}

	@Test
	public void checkRowUsesCheckNumberAndRuntimeMessage() {
		AssertionResultDTO check = checkRow(2, "failed", "Check 2 failed: actual [90], expected [100]", "90", "100");
		assertTrue(AssertionCheckFormatter.isCheckRow(check));
		assertEquals("[Mapper] check [2]", AssertionCheckFormatter.activityLabel(check));
		assertEquals("Mapper [check 2]", AssertionCheckFormatter.activityDisplayName(check));
		assertEquals("Check 2 failed: actual [90], expected [100]", AssertionCheckFormatter.failureReason(check));
	}

	@Test
	public void legacyRowKeepsItsNameAndShowsTheRuntimeMessage() {
		AssertionResultDTO legacy = new AssertionResultDTO();
		legacy.setActivityName("Mapper");
		legacy.setAssertionStatus("failed");
		legacy.setMessage("some engine message");
		assertFalse(AssertionCheckFormatter.isCheckRow(legacy));
		assertEquals("[Mapper]", AssertionCheckFormatter.activityLabel(legacy));
		assertEquals("Mapper", AssertionCheckFormatter.activityDisplayName(legacy));
		// AMBW-60033 : the Gold file text is only for Gold file assertions
		assertEquals("some engine message", AssertionCheckFormatter.failureReason(legacy));
	}

	@Test
	public void checkRowWithoutMessageShowsTheExpectedAndActualValues() {
		AssertionResultDTO check = checkRow(1, "failed", null, "a", "b");
		assertEquals("expected 'b' but was 'a'", AssertionCheckFormatter.failureReason(check));
	}

	@Test
	public void goldFileReasonIsOnlyForGoldFileAssertions() {
		AssertionResultDTO gold = failedRow("BuildResponse", "ActivityWithGoldFile");
		AssertionResultDTO activity = failedRow("BuildResponse", "Activity");
		AssertionResultDTO primitive = failedRow("Mapper1", "Primitive");
		primitive.setGoldInput("<ns:Title>My Life and Times1</ns:Title>");
		primitive.setStartElementNameTag("<ns:Title>");
		primitive.setEndElementNameTag("</ns:Title>");
		primitive.setActivityOutput("<tns:Book xmlns:tns=\"urn:x\"><tns:Title>My Life</tns:Title></tns:Book>");

		assertEquals(AssertionCheckFormatter.GOLD_FILE_REASON, AssertionCheckFormatter.failureReason(gold));
		assertEquals(AssertionCheckFormatter.ACTIVITY_REASON, AssertionCheckFormatter.failureReason(activity));
		assertEquals("expected 'My Life and Times1' but was 'My Life'", AssertionCheckFormatter.failureReason(primitive));
	}

	@Test
	public void legacyPrimitiveRowNeverShowsAnXPathAsTheExpectedValue() {
		AssertionResultDTO row = failedRow("Mapper", "Primitive");
		// what TestFileParser keeps when the gold side of the test is an XPath expression
		row.setGoldInput("<name>" + AssertionValues.NOT_AVAILABLE + "</name>");
		row.setStartElementNameTag("<name>");
		row.setEndElementNameTag("</name>");
		row.setActivityOutput("<root><name>John</name></root>");
		assertEquals("expected n/a but was 'John'", AssertionCheckFormatter.failureReason(row));
	}

	@Test
	public void checkRowOfAnAssertionItemShowsLabelCheckNameAndValues() {
		AssertionResultDTO row = failedRow("MapOrder", "Primitive");
		row.setCheckIndex(2);
		row.setAssertionIndex(1);
		row.setAssertionCheckIndex(2);
		row.setAssertionLabel("order fields");
		row.setCheckName("currency");
		row.setExpected("USD");
		row.setActual("EUR");
		row.setMessage("BX-200006: Assertion error @MapOrder");

		assertEquals("[MapOrder] assertion [order fields] check [currency]", AssertionCheckFormatter.activityLabel(row));
		assertEquals("MapOrder [order fields] [currency]", AssertionCheckFormatter.activityDisplayName(row));
		assertEquals("currency: expected 'USD' but was 'EUR'", AssertionCheckFormatter.failureReason(row));
		assertEquals("currency: expected 'USD' but was 'EUR'", AssertionCheckFormatter.failureSummary(row));
		assertTrue(AssertionCheckFormatter.comparesValues(row));
	}

	@Test
	public void errorRowsTellWhyTheAssertionWasNotEvaluated() {
		AssertionResultDTO compile = failedRow("MapOrder", "Primitive");
		compile.setErrorType("COMPILE");
		compile.setMessage("XTSE0010: unknown element");
		assertTrue(AssertionCheckFormatter.isError(compile));
		assertEquals("the assertion could not be compiled (COMPILE): XTSE0010: unknown element", AssertionCheckFormatter.failureReason(compile));

		AssertionResultDTO runner = failedRow("N/A", null);
		assertTrue(AssertionCheckFormatter.isRunnerError(runner));
		assertTrue(AssertionCheckFormatter.isError(runner));
		assertEquals(AssertionCheckFormatter.RUNNER_ERROR_REASON, AssertionCheckFormatter.failureReason(runner));
		runner.setMessage("Failed to find process definition");
		assertEquals("Failed to find process definition", AssertionCheckFormatter.failureReason(runner));

		assertFalse(AssertionCheckFormatter.isError(failedRow("MapOrder", "Primitive")));
	}

	@Test
	public void consoleLineShowsTheNameAndTheValues() {
		AssertionResultDTO row = failedRow("MapOrder", "Primitive");
		row.setCheckName("currency");
		row.setExpected("USD");
		row.setActual("EUR");
		assertEquals("FAILED  MapOrder [order fields] [currency] - currency: expected 'USD' but was 'EUR'",
				AssertionCheckFormatter.rowSummary("MapOrder [order fields] [currency]", row));

		AssertionResultDTO error = failedRow("MapOrder", "Primitive");
		error.setErrorType("EVALUATION");
		error.setMessage("XPTY0004:\n  more than one item");
		assertEquals("ERROR   MapOrder - the assertion could not be evaluated (EVALUATION): XPTY0004: more than one item",
				AssertionCheckFormatter.rowSummary("MapOrder", error));

		assertEquals("SKIPPED SendMail - activity not executed",
				AssertionCheckFormatter.rowSummary("SendMail", skippedRow("SendMail", "NOT_EXECUTED")));
	}

	@Test
	public void statusHelpersTreatAnUnknownStatusAsFailed() {
		AssertionResultDTO unknown = failedRow("Mapper", "Primitive");
		unknown.setAssertionStatus(null);
		assertTrue(AssertionCheckFormatter.isFailed(unknown));
		AssertionResultDTO skipped = skippedRow("SendMail", "NOT_EXECUTED");
		assertTrue(AssertionCheckFormatter.isSkipped(skipped));
		assertFalse(AssertionCheckFormatter.isFailed(skipped));
		assertEquals("activity not executed", AssertionCheckFormatter.skipReason(skipped));
		assertEquals("activity not found", AssertionCheckFormatter.skipReason(skippedRow("Gone", "NOT_FOUND")));
	}

	@Test
	public void skippedAssertionsComeFromTheRowsOrTheCounters() {
		TestCaseResultDTO withRows = new TestCaseResultDTO();
		withRows.setAssertions(3);
		withRows.setAssertionsRun(2);
		addResult(withRows, skippedRow("SendMail", "NOT_EXECUTED"));
		assertEquals(1, AssertionCheckFormatter.skippedAssertions(withRows));

		TestCaseResultDTO counted = new TestCaseResultDTO();
		counted.setAssertions(3);
		counted.setAssertionsRun(1);
		counted.setAssertionFailure(1);
		assertEquals(1, AssertionCheckFormatter.skippedAssertions(counted));

		// a loop reports more rows than assertions: never a negative count
		TestCaseResultDTO loop = new TestCaseResultDTO();
		loop.setAssertions(1);
		loop.setAssertionsRun(3);
		assertEquals(0, AssertionCheckFormatter.skippedAssertions(loop));

		// AMBW-46991 : a test case that could not run
		TestCaseResultDTO notRun = new TestCaseResultDTO();
		notRun.setProcessFailures(1);
		assertEquals(0, AssertionCheckFormatter.skippedAssertions(notRun));
	}

	@Test
	public void executedAssertionsAreTheRowsWithAVerdict() {
		TestCaseResultDTO testCase = new TestCaseResultDTO();
		addResult(testCase, checkRow(1, "passed", null, "a", "a"));
		addResult(testCase, checkRow(2, "failed", null, "b", "c"));
		addResult(testCase, skippedRow("SendMail", "NOT_EXECUTED"));
		addResult(testCase, failedRow("N/A", null));
		assertEquals(2, AssertionCheckFormatter.executedAssertions(testCase));
	}

	@Test
	public void junitReportHasOneTestCasePerCheck(@TempDir Path dir) throws Exception {
		TestCaseResultDTO testCase = new TestCaseResultDTO();
		testCase.setTestCaseFile("Tests/Process.bwt");
		testCase.setAssertions(3);
		testCase.setAssertionsRun(2);
		testCase.setAssertionFailure(1);
		testCase.setActivityAssertions(1);
		addResult(testCase, checkRow(1, "passed", "Check 1 passed", "a", "a"));
		addResult(testCase, checkRow(2, "failed", "Check 2 failed: actual [90], expected [100]", "90", "100"));
		addResult(testCase, checkRow(3, "passed", "Check 3 passed", "x", "x"));

		AssertionResultDTO legacy = new AssertionResultDTO();
		legacy.setActivityName("Log");
		legacy.setAssertionStatus("passed");
		legacy.setAssertionMode("XPath");
		TestCaseResultDTO legacyCase = new TestCaseResultDTO();
		legacyCase.setTestCaseFile("Tests/Legacy.bwt");
		legacyCase.setAssertions(1);
		legacyCase.setAssertionsRun(1);
		addResult(legacyCase, legacy);

		String junit = generateJunit(dir, testCase, legacyCase);

		assertTrue(junit.contains("<testcase name=\"Mapper [check 1]\""), junit);
		assertTrue(junit.contains("<testcase name=\"Mapper [check 2]\""), junit);
		assertTrue(junit.contains("<testcase name=\"Mapper [check 3]\""), junit);
		assertTrue(junit.contains("<failure message=\"Check 2 failed: actual [90], expected [100]\""), junit);
		// legacy row keeps its plain name
		assertTrue(junit.contains("<testcase name=\"Log\""), junit);
		// AMBW-60033 : counts of the written test cases; the legacy 'failure' attribute is kept next to 'failures'
		assertTrue(junit.contains(" tests=\"4\" failures=\"1\" failure=\"1\" errors=\"0\" skipped=\"0\""), junit);
	}

	@SuppressWarnings("unchecked")
	private static void addResult(TestCaseResultDTO testCase, AssertionResultDTO result) {
		testCase.getAssertionResult().add(result);
	}

	@SuppressWarnings("unchecked")
	private static String generateJunit(Path dir, TestCaseResultDTO... testCases) throws Exception {
		TestSetResultDTO testSet = new TestSetResultDTO();
		testSet.setProcessName("demo.Process");
		testSet.setPackageName("demo");
		for (TestCaseResultDTO testCase : testCases) {
			testSet.getTestCaseResult().add(testCase);
		}
		TestSuiteResultDTO suite = new TestSuiteResultDTO();
		suite.getTestSetResult().add(testSet);
		CompleteReportDTO report = new CompleteReportDTO();
		report.getModuleResult().add(suite);

		File reportFile = dir.resolve("bwtestreport.xml").toFile();
		Marshaller marshaller = JAXBContext.newInstance(CompleteReportDTO.class).createMarshaller();
		marshaller.marshal(report, reportFile);

		String xml = new String(Files.readAllBytes(reportFile.toPath()), StandardCharsets.UTF_8);
		assertTrue(xml.contains("<checkIndex>2</checkIndex>"), xml);
		assertTrue(xml.contains("<activityAssertions>1</activityAssertions>"), xml);

		File junitFile = dir.resolve("generatedJunitReport.xml").toFile();
		new GeneratejunitReport().genereateReport(reportFile.getPath(), junitFile.getPath());
		return new String(Files.readAllBytes(junitFile.toPath()), StandardCharsets.UTF_8);
	}

	private static AssertionResultDTO checkRow(int index, String status, String message, String actual, String expected) {
		AssertionResultDTO result = new AssertionResultDTO();
		result.setActivityName("Mapper");
		result.setCheckIndex(index);
		result.setAssertionStatus(status);
		result.setMessage(message);
		result.setActivityOutput(actual);
		result.setGoldInput(expected);
		result.setAssertionMode("Primitive");
		return result;
	}

	private static AssertionResultDTO failedRow(String activity, String mode) {
		AssertionResultDTO result = new AssertionResultDTO();
		result.setActivityName(activity);
		result.setAssertionStatus("failed");
		result.setAssertionMode(mode);
		return result;
	}

	private static AssertionResultDTO skippedRow(String activity, String errorType) {
		AssertionResultDTO result = new AssertionResultDTO();
		result.setActivityName(activity);
		result.setAssertionStatus("skipped");
		result.setErrorType(errorType);
		return result;
	}
}
