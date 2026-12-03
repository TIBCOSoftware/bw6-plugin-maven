package com.tibco.bw.maven.plugin.test.helpers;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.tibco.bw.maven.plugin.test.dto.AssertionDTO;
import com.tibco.bw.maven.plugin.test.dto.AssertionResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestCaseDTO;
import com.tibco.bw.maven.plugin.test.dto.TestCaseResultDTO;

/**
 * Tests for AMBW-60033 : the declared assertions that an older BW runtime did not execute (it only counts them)
 * are added as skipped rows named after their activity; a runtime that reports them itself is left alone.
 */
public class NotExecutedAssertionsTest {

	@Test
	public void missingAssertionsOfAnOlderRuntimeBecomeSkippedRows() {
		TestCaseDTO declared = declared("LogOrder", "BuildResponse", "SendMail");
		TestCaseResultDTO result = result(3, 1, 0, "LogOrder");

		assertEquals(2, NotExecutedAssertions.addMissingRows(declared, result));

		List<AssertionResultDTO> rows = rows(result);
		assertEquals(3, rows.size());
		assertEquals("BuildResponse", rows.get(1).getActivityName());
		assertEquals("skipped", rows.get(1).getAssertionStatus());
		assertEquals("NOT_EXECUTED", rows.get(1).getErrorType());
		assertEquals("BuildResponse-xpdl", rows.get(1).getLocation());
		assertEquals("Primitive", rows.get(1).getAssertionMode());
		assertEquals("SendMail", rows.get(2).getActivityName());
		assertEquals(2, AssertionCheckFormatter.skippedAssertions(result));
	}

	@Test
	public void aLoopDoesNotHideAnAssertionThatDidNotRun() {
		// LogItem ran three times, SendMail never: the counters say -1 skipped
		TestCaseResultDTO result = result(2, 3, 0, "LogItem", "LogItem", "LogItem");
		assertEquals(1, NotExecutedAssertions.addMissingRows(declared("LogItem", "SendMail"), result));
		assertEquals("SendMail", rows(result).get(3).getActivityName());
	}

	@Test
	public void theCountersLimitTheRowsWhenNoActivityRanTwice() {
		// the activity was renamed in the process: its result carries the new name, nothing was skipped
		TestCaseResultDTO result = result(2, 2, 0, "MapperRenamed", "Log");
		assertEquals(0, NotExecutedAssertions.addMissingRows(declared("Mapper", "Log"), result));
		assertEquals(2, rows(result).size());
	}

	@Test
	public void aSecondAssertionOnTheSameActivityThatWasDroppedIsReported() {
		TestCaseResultDTO result = result(2, 1, 0, "BuildResponse");
		assertEquals(1, NotExecutedAssertions.addMissingRows(declared("BuildResponse", "BuildResponse"), result));
		assertEquals("BuildResponse", rows(result).get(1).getActivityName());
	}

	@Test
	public void resultsThatAlreadyNameTheirAssertionsAreLeftAlone() {
		// an AMBW-60033 runtime reports activityAssertions and its own skipped rows
		TestCaseResultDTO current = result(3, 1, 0, "LogOrder");
		current.setActivityAssertions(3);
		assertEquals(0, NotExecutedAssertions.addMissingRows(declared("LogOrder", "BuildResponse", "SendMail"), current));

		TestCaseResultDTO withSkippedRow = result(2, 1, 0, "LogOrder");
		AssertionResultDTO skipped = new AssertionResultDTO();
		skipped.setActivityName("SendMail");
		skipped.setAssertionStatus("skipped");
		add(withSkippedRow, skipped);
		assertEquals(0, NotExecutedAssertions.addMissingRows(declared("LogOrder", "SendMail"), withSkippedRow));

		// the test case could not run: its error explains why nothing was executed
		TestCaseResultDTO notRun = result(0, 0, 0, "N/A");
		notRun.setProcessFailures(1);
		assertEquals(0, NotExecutedAssertions.addMissingRows(declared("LogOrder"), notRun));

		assertEquals(0, NotExecutedAssertions.addMissingRows(null, result(1, 0, 0)));
	}

	@SuppressWarnings("unchecked")
	private static TestCaseDTO declared(String... activities) {
		TestCaseDTO testCase = new TestCaseDTO();
		for (String activity : activities) {
			AssertionDTO assertion = new AssertionDTO();
			assertion.setActivityId(activity);
			assertion.setLocation(activity + "-xpdl");
			assertion.setAssertionMode("Primitive");
			testCase.getAssertionList().add(assertion);
		}
		return testCase;
	}

	private static TestCaseResultDTO result(int assertions, int passed, int failed, String... reportedActivities) {
		TestCaseResultDTO result = new TestCaseResultDTO();
		result.setAssertions(assertions);
		result.setAssertionsRun(passed);
		result.setAssertionFailure(failed);
		for (String activity : reportedActivities) {
			AssertionResultDTO row = new AssertionResultDTO();
			row.setActivityName(activity);
			row.setAssertionStatus("passed");
			add(result, row);
		}
		return result;
	}

	@SuppressWarnings("unchecked")
	private static void add(TestCaseResultDTO result, AssertionResultDTO row) {
		result.getAssertionResult().add(row);
	}

	private static List<AssertionResultDTO> rows(TestCaseResultDTO result) {
		List<AssertionResultDTO> rows = new ArrayList<>();
		for (Object row : result.getAssertionResult()) {
			rows.add((AssertionResultDTO) row);
		}
		return rows;
	}
}
