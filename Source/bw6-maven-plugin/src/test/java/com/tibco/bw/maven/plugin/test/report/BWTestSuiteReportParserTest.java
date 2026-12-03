package com.tibco.bw.maven.plugin.test.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.apache.maven.plugin.logging.SystemStreamLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.tibco.bw.maven.plugin.test.dto.AssertionResultDTO;
import com.tibco.bw.maven.plugin.test.dto.CompleteReportDTO;
import com.tibco.bw.maven.plugin.test.dto.ModuleInfoDTO;
import com.tibco.bw.maven.plugin.test.dto.TestCaseResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSetResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSuiteResultDTO;
import com.tibco.bw.maven.plugin.test.helpers.AssertionCheckFormatter;
import com.tibco.bw.maven.plugin.test.helpers.BWTestConfig;
import com.tibco.bw.maven.plugin.test.report.BWTestSuiteReportParser.PackageTestDetails;
import com.tibco.bw.maven.plugin.test.report.BWTestSuiteReportParser.ProcessFileTestDetails;

/**
 * Tests for AMBW-60033 : the HTML report counts the assertions that ran and the ones that were skipped, names the
 * failed checks like the JUnit report and shows their expected and actual values.
 */
public class BWTestSuiteReportParserTest {

	@BeforeEach
	public void setUp() {
		BWTestConfig.INSTANCE.setLogger(new SystemStreamLog());
		BWTestConfig.INSTANCE.setTestSuiteName(null);
	}

	@Test
	public void testCaseDetailsShowValuesSkippedAssertionsAndProcessErrors() {
		TestCaseResultDTO testCase = new TestCaseResultDTO();
		testCase.setTestCaseFile("/OrderService/Tests/OrderProcessTest.bwt");
		testCase.setAssertions(5);
		testCase.setAssertionsRun(2);
		testCase.setAssertionFailure(2);
		add(testCase, row("LogOrder", "passed", "Primitive"));
		AssertionResultDTO currency = row("MapOrder", "failed", "Primitive");
		currency.setCheckIndex(2);
		currency.setAssertionIndex(1);
		currency.setAssertionCheckIndex(2);
		currency.setAssertionLabel("order fields");
		currency.setCheckName("currency");
		currency.setExpected("USD");
		currency.setActual("EUR");
		add(testCase, currency);
		AssertionResultDTO status = row("MapOrder", "passed", "Primitive");
		status.setCheckIndex(3);
		status.setAssertionIndex(1);
		status.setAssertionCheckIndex(3);
		status.setAssertionLabel("order fields");
		status.setCheckName("status");
		add(testCase, status);
		AssertionResultDTO response = row("BuildResponse", "failed", "Activity");
		response.setGoldInput("<Order><status>ACCEPTED</status></Order>");
		response.setActivityOutput("<Order><status>REJECTED</status></Order>");
		add(testCase, response);
		AssertionResultDTO sendMail = row("SendMail", "skipped", "Primitive");
		sendMail.setErrorType("NOT_EXECUTED");
		add(testCase, sendMail);

		TestCaseResultDTO faulted = new TestCaseResultDTO();
		faulted.setTestCaseFile("/OrderService/Tests/Fault.bwt");
		faulted.setAssertions(1);
		faulted.setProcessFailures(1);

		BWTestSuiteReportParser parser = new BWTestSuiteReportParser(report(testCase, faulted));

		PackageTestDetails details = parser.getPackageMap().get("com.example.order");
		ProcessFileTestDetails file = details.getProcessDetails().get(0).getFileTestDetails().get(0);
		// rows with a verdict (2 passed, 2 failed); the passed count alone was shown before
		assertEquals(4, file.getTotalAssertions());
		assertEquals(1, file.getSkipped());
		assertEquals(Arrays.asList("SendMail"), file.getSkippedAssertions());
		assertEquals(Arrays.asList("MapOrder [order fields] [currency]", "BuildResponse"), file.getAssertionFailures());
		String checkFailure = file.getFailureData().get(0);
		assertTrue(checkFailure.contains("[MapOrder] assertion [order fields] check [currency]"), checkFailure);
		assertTrue(checkFailure.contains("[Reason] - currency: expected 'USD' but was 'EUR' [Expected:  USD] [Actual:  EUR]"), checkFailure);
		String activityFailure = file.getFailureData().get(1);
		assertTrue(activityFailure.contains("[Reason] - " + AssertionCheckFormatter.ACTIVITY_REASON), activityFailure);
		assertTrue(activityFailure.contains("[Mismatch:  text value at /Order[1]/status[1]/text()[1]: expected 'ACCEPTED' but was 'REJECTED']"), activityFailure);

		ProcessFileTestDetails faultedFile = details.getProcessDetails().get(0).getFileTestDetails().get(1);
		assertEquals(1, faultedFile.getErrors());
		// the not executed assertion of the faulted test case is only counted by an older runtime
		assertEquals(1, faultedFile.getSkipped());
		assertEquals(2, details.getSkipped());
		assertEquals("2", parser.getSummary().getSkipped());
		assertEquals("1", parser.getSummary().getErrors());
	}

	@SuppressWarnings("unchecked")
	private static CompleteReportDTO report(TestCaseResultDTO... testCases) {
		TestSetResultDTO testSet = new TestSetResultDTO();
		testSet.setProcessName("com.example.order.OrderProcess");
		testSet.setPackageName("com.example.order");
		testSet.getTestCaseResult().addAll(Arrays.asList(testCases));
		ModuleInfoDTO module = new ModuleInfoDTO();
		module.setModuleName("OrderService");
		TestSuiteResultDTO suite = new TestSuiteResultDTO();
		suite.setModuleInfo(module);
		suite.getTestSetResult().add(testSet);
		CompleteReportDTO report = new CompleteReportDTO();
		report.getModuleResult().add(suite);
		return report;
	}

	@SuppressWarnings("unchecked")
	private static void add(TestCaseResultDTO testCase, AssertionResultDTO row) {
		testCase.getAssertionResult().add(row);
	}

	private static AssertionResultDTO row(String activity, String status, String mode) {
		AssertionResultDTO row = new AssertionResultDTO();
		row.setActivityName(activity);
		row.setAssertionStatus(status);
		row.setAssertionMode(mode);
		return row;
	}
}
