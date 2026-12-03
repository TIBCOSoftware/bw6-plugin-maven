package com.tibco.bw.maven.plugin.test.helpers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.tibco.bw.maven.plugin.test.dto.AssertionDTO;
import com.tibco.bw.maven.plugin.test.dto.AssertionResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestCaseDTO;
import com.tibco.bw.maven.plugin.test.dto.TestCaseResultDTO;

/**
 * AMBW-60033 : a BW runtime with AMBW-60033 reports every declared assertion that was not executed as a
 * {@code skipped} row. Older runtimes only count them ({@code assertions - assertionsRun - assertionFailure}),
 * so the reports could not name them. This adds the missing {@code skipped} rows, named after the activity of
 * the declared assertion, to the result of such a runtime.
 */
public final class NotExecutedAssertions {

	private NotExecutedAssertions() {
	}

	/**
	 * Adds a {@code skipped} row for every declared assertion that has no result row. Nothing is added for a
	 * runtime that reports not-executed assertions itself (it reports {@code activityAssertions}), for a test
	 * case that already has skipped rows, or for a test case that could not run at all (row {@code N/A}).
	 *
	 * Declared assertions are matched to result rows by activity name, as older runtimes report nothing else.
	 * Without repeated rows (no loops) the runtime counters are exact and cap the number of rows added.
	 *
	 * @param declared the test case sent to the runtime
	 * @param result the result of that test case
	 * @return the number of rows added
	 */
	@SuppressWarnings("unchecked")
	public static int addMissingRows(TestCaseDTO declared, TestCaseResultDTO result) {
		if (declared == null || result == null || result.getActivityAssertions() > 0) {
			return 0;
		}
		Map<String, Integer> reported = new HashMap<>();
		boolean repeated = false;
		for (Object item : result.getAssertionResult()) {
			if (!(item instanceof AssertionResultDTO)) {
				continue;
			}
			AssertionResultDTO row = (AssertionResultDTO) item;
			if (AssertionCheckFormatter.isSkipped(row) || AssertionCheckFormatter.isRunnerError(row)) {
				return 0;
			}
			repeated |= reported.merge(String.valueOf(row.getActivityName()), 1, Integer::sum) > 1;
		}
		List<AssertionDTO> missing = new ArrayList<>();
		for (Object item : declared.getAssertionList()) {
			if (item instanceof AssertionDTO) {
				AssertionDTO assertion = (AssertionDTO) item;
				Integer rows = reported.get(String.valueOf(assertion.getActivityId()));
				if (rows == null || rows.intValue() == 0) {
					missing.add(assertion);
				} else {
					reported.put(String.valueOf(assertion.getActivityId()), rows - 1);
				}
			}
		}
		int count = repeated ? missing.size() : Math.min(missing.size(), AssertionCheckFormatter.skippedAssertions(result));
		for (int i = 0; i < count; i++) {
			AssertionDTO assertion = missing.get(i);
			AssertionResultDTO row = new AssertionResultDTO();
			row.setActivityName(assertion.getActivityId());
			row.setAssertionStatus(AssertionCheckFormatter.STATUS_SKIPPED);
			row.setErrorType(AssertionCheckFormatter.NOT_EXECUTED);
			row.setAssertionMode(assertion.getAssertionMode());
			row.setLocation(assertion.getLocation());
			result.getAssertionResult().add(row);
		}
		return count;
	}
}
