package com.tibco.bw.maven.plugin.test.helpers;

import com.tibco.bw.maven.plugin.test.dto.AssertionResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestCaseResultDTO;

/**
 * AMBW-55154 : an activity assertion can carry several checks. The BW runtime then
 * reports one assertionResult per check (checkIndex greater than 0) and counts assertions per
 * check, plus the number of activity assertions in activityAssertions.
 *
 * AMBW-60033 : a row can also name its assertion and its check, carry the expected and actual
 * values of a failed check, tell why an assertion could not be evaluated (errorType), or report a
 * declared assertion that was not executed (status skipped).
 *
 * Older runtimes send none of these fields, so every helper here falls back to the legacy output.
 */
public final class AssertionCheckFormatter {

	public static final String GOLD_FILE_REASON = "Validation failed against Gold file. Please compare Activity output against Gold output values";

	/** Reason of a failed Activity assertion whose expected output is part of the assertion (no Gold file). */
	public static final String ACTIVITY_REASON = "Validation failed against the expected Activity output. Please compare Activity output against the expected output values";

	/** Reason of a test case that could not run, when the runtime gives no message. */
	public static final String RUNNER_ERROR_REASON = "Could be a read input or write output error.  Please check error message on console";

	/** Status of a passed row. */
	public static final String STATUS_PASSED = "passed";

	/** Status of a failed row. */
	public static final String STATUS_FAILED = "failed";

	/** Status of a declared assertion that was not executed. */
	public static final String STATUS_SKIPPED = "skipped";

	/** errorType of a declared assertion whose activity did not run. */
	public static final String NOT_EXECUTED = "NOT_EXECUTED";

	/** errorType of a declared assertion whose activity was not found in the process. */
	public static final String NOT_FOUND = "NOT_FOUND";

	/** errorType of the row reported for a test file that could not be read. */
	public static final String INVALID_TEST_FILE = "INVALID_TEST_FILE";

	/** Assertion mode of a Primitive assertion. */
	public static final String MODE_PRIMITIVE = "Primitive";

	/** Assertion mode of an Activity assertion whose expected output is part of the assertion. */
	public static final String MODE_ACTIVITY = "Activity";

	/** Assertion mode of an Activity assertion whose expected output is a Gold file. */
	public static final String MODE_GOLD_FILE = "ActivityWithGoldFile";

	private static final int MAX_VALUE_LENGTH = 200;

	private static final int MAX_SUMMARY_LENGTH = 300;

	private AssertionCheckFormatter() {
	}

	/**
	 * Suffix for the "Total Assertion: N" line, e.g. " (3 checks in 1 activity assertion)".
	 * Empty when the runtime did not report activity assertions, or when every activity
	 * assertion is a single check (the numbers would be identical).
	 */
	public static String assertionCountSuffix(int assertions, int activityAssertions) {
		if (activityAssertions <= 0 || activityAssertions == assertions) {
			return "";
		}
		return " (" + assertions + (assertions == 1 ? " check" : " checks") + " in "
				+ activityAssertions + (activityAssertions == 1 ? " activity assertion" : " activity assertions") + ")";
	}

	/**
	 * Adds a test case's activity assertions to a running total. Returns -1 once any
	 * test case has not reported them (older runtime), so the summary keeps its
	 * previous format; start the total at 0.
	 */
	public static int sumActivityAssertions(int runningTotal, int activityAssertions) {
		if (runningTotal < 0 || activityAssertions <= 0) {
			return -1;
		}
		return runningTotal + activityAssertions;
	}

	public static boolean isCheckRow(AssertionResultDTO assertion) {
		return assertion != null && assertion.getCheckIndex() > 0;
	}

	/**
	 * @param row a result row
	 * @return true when the row passed
	 */
	public static boolean isPassed(AssertionResultDTO row) {
		return row != null && STATUS_PASSED.equals(row.getAssertionStatus());
	}

	/**
	 * @param row a result row
	 * @return true when the row reports a declared assertion that was not executed
	 */
	public static boolean isSkipped(AssertionResultDTO row) {
		return row != null && STATUS_SKIPPED.equals(row.getAssertionStatus());
	}

	/**
	 * Any row that neither passed nor was skipped counts as failed, also with an unknown status.
	 *
	 * @param row a result row
	 * @return true when the row failed
	 */
	public static boolean isFailed(AssertionResultDTO row) {
		return row != null && !isPassed(row) && !isSkipped(row);
	}

	/**
	 * @param row a result row
	 * @return true for the row reported when the test case could not run (activity name {@code N/A})
	 */
	public static boolean isRunnerError(AssertionResultDTO row) {
		return row != null && AssertionRowNames.RUNNER_ERROR_ACTIVITY.equals(row.getActivityName());
	}

	/**
	 * @param row a result row
	 * @return true for a failed row that reports an error instead of a failed comparison
	 */
	public static boolean isError(AssertionResultDTO row) {
		return isFailed(row) && (isRunnerError(row) || !isBlank(row.getErrorType()));
	}

	/**
	 * Assertions of a test case that were not executed: the skipped rows, or for a runtime that only
	 * counts them, {@code assertions - (assertionsRun + assertionFailure)}.
	 *
	 * @param testCase a test case result
	 * @return the number of assertions that were not executed, never negative
	 */
	public static int skippedAssertions(TestCaseResultDTO testCase) {
		int rows = 0;
		for (Object row : testCase.getAssertionResult()) {
			if (row instanceof AssertionResultDTO && isSkipped((AssertionResultDTO) row)) {
				rows++;
			}
		}
		int counted = testCase.getAssertions() - (testCase.getAssertionsRun() + testCase.getAssertionFailure());
		// AMBW-46991 : a test case that could not run reports more process failures than assertions
		if (testCase.getAssertions() < testCase.getProcessFailures()) {
			counted = 0;
		}
		return Math.max(rows, counted);
	}

	/**
	 * @param testCase a test case result
	 * @return the number of rows with a verdict (passed or failed), without the row of a test case that could not run
	 */
	public static int executedAssertions(TestCaseResultDTO testCase) {
		int executed = 0;
		for (Object row : testCase.getAssertionResult()) {
			if (row instanceof AssertionResultDTO) {
				AssertionResultDTO result = (AssertionResultDTO) row;
				if (!isSkipped(result) && !isRunnerError(result)) {
					executed++;
				}
			}
		}
		return executed;
	}

	/**
	 * Activity part of the failure line : "[Mapper]" or, for a check row, "[Mapper] check [2]",
	 * "[Mapper] check [currency]" or "[Mapper] assertion [order fields] check [currency]".
	 */
	public static String activityLabel(AssertionResultDTO assertion) {
		String label = "[" + assertion.getActivityName() + "]";
		if (isCheckRow(assertion)) {
			if (assertion.getAssertionIndex() > 0) {
				label = label + " assertion [" + assertionLabelOf(assertion) + "]";
			}
			label = label + " check [" + checkLabelOf(assertion) + "]";
		}
		return label;
	}

	/**
	 * Activity name of a single row : "Mapper", "Mapper [check 2]" or "Mapper [order fields] [currency]".
	 * The reports use {@link AssertionRowNames}, which also knows the other rows of the test case.
	 */
	public static String activityDisplayName(AssertionResultDTO assertion) {
		if (isCheckRow(assertion)) {
			String name = assertion.getActivityName();
			if (assertion.getAssertionIndex() > 0) {
				name = name + " [" + AssertionRowNames.token(assertionLabelOf(assertion)) + "]";
			}
			String check = assertion.getAssertionCheckIndex() > 0 && !isBlank(assertion.getCheckName())
					? assertion.getCheckName() : "check " + AssertionRowNames.checkNumberOf(assertion);
			return name + " [" + AssertionRowNames.token(check) + "]";
		}
		return assertion.getActivityName();
	}

	/**
	 * Failure reason of a failed row: the expected and actual values of a failed check (e.g. "currency:
	 * expected 'USD' but was 'EUR'"), the runtime message for an AMBW-55154 check row, the error of an
	 * assertion that could not be evaluated, or the generic text of an Activity or Gold file assertion.
	 * An XPath expression is never shown as a value.
	 */
	public static String failureReason(AssertionResultDTO assertion) {
		if (isRunnerError(assertion)) {
			return isBlank(assertion.getMessage()) ? RUNNER_ERROR_REASON : assertion.getMessage().trim();
		}
		if (!isBlank(assertion.getErrorType())) {
			String reason = errorDescription(assertion.getErrorType()) + " (" + assertion.getErrorType().trim() + ")";
			return isBlank(assertion.getMessage()) ? reason : reason + ": " + assertion.getMessage().trim();
		}
		if (AssertionValues.hasCheckValues(assertion)) {
			return mismatch(assertion.getCheckName(), AssertionValues.expected(assertion), AssertionValues.actual(assertion));
		}
		if (isCheckRow(assertion) && !isBlank(assertion.getMessage())) {
			return assertion.getMessage().trim();
		}
		String mode = assertion.getAssertionMode();
		if (MODE_GOLD_FILE.equals(mode)) {
			return GOLD_FILE_REASON;
		}
		if (MODE_ACTIVITY.equals(mode)) {
			return ACTIVITY_REASON;
		}
		if (MODE_PRIMITIVE.equals(mode)) {
			String expected = AssertionValues.expected(assertion);
			String actual = AssertionValues.actual(assertion);
			if (!AssertionValues.NOT_AVAILABLE.equals(expected) || !AssertionValues.NOT_AVAILABLE.equals(actual)) {
				return mismatch(null, expected, actual);
			}
		}
		return isBlank(assertion.getMessage()) ? "Assertion failed" : assertion.getMessage().trim();
	}

	/**
	 * One line about a failed row for the console and the JUnit report: {@link #failureReason} or, for an
	 * Activity or Gold file assertion, the first difference between the activity output and the expected output.
	 *
	 * @param row a failed row
	 * @return the summary
	 */
	public static String failureSummary(AssertionResultDTO row) {
		if (!isError(row) && !AssertionValues.hasCheckValues(row)
				&& (MODE_ACTIVITY.equals(row.getAssertionMode()) || MODE_GOLD_FILE.equals(row.getAssertionMode()))) {
			String difference = GoldOutputDiff.firstDifference(row.getActivityOutput(), row.getGoldInput());
			if (difference != null) {
				return (MODE_GOLD_FILE.equals(row.getAssertionMode()) ? "output differs from the Gold file: " : "output differs from the expected output: ") + difference;
			}
		}
		return failureReason(row);
	}

	/**
	 * One console line about a row that did not pass, e.g.
	 * "FAILED  MapOrder [order fields] [currency] - currency: expected 'USD' but was 'EUR'".
	 *
	 * @param name the report name of the row, see {@link AssertionRowNames}
	 * @param row a row that did not pass
	 * @return the line
	 */
	public static String rowSummary(String name, AssertionResultDTO row) {
		String kind;
		String reason;
		if (isSkipped(row)) {
			kind = "SKIPPED";
			reason = skipReason(row);
		} else {
			kind = isError(row) ? "ERROR  " : "FAILED ";
			reason = failureSummary(row).replaceAll("\\s*[\\r\\n]+\\s*", " ");
		}
		return kind + " " + name + " - " + XmlText.abbreviate(reason, MAX_SUMMARY_LENGTH);
	}

	/**
	 * @param row a skipped row
	 * @return why the assertion was not executed, e.g. "activity not executed"
	 */
	public static String skipReason(AssertionResultDTO row) {
		if (NOT_FOUND.equals(row.getErrorType())) {
			return "activity not found";
		}
		if (isBlank(row.getErrorType()) || NOT_EXECUTED.equals(row.getErrorType())) {
			return "activity not executed";
		}
		return "assertion not evaluated (" + row.getErrorType().trim() + ")";
	}

	/**
	 * @param row a result row
	 * @return true when the expected and actual values of the row are values of a check, false when they are the
	 *         activity output and the expected output of an Activity or Gold file assertion
	 */
	public static boolean comparesValues(AssertionResultDTO row) {
		return AssertionValues.hasCheckValues(row)
				|| (!MODE_ACTIVITY.equals(row.getAssertionMode()) && !MODE_GOLD_FILE.equals(row.getAssertionMode()));
	}

	private static String mismatch(String checkName, String expected, String actual) {
		String prefix = isBlank(checkName) ? "" : checkName.trim() + ": ";
		return prefix + "expected " + quoted(expected) + " but was " + quoted(actual);
	}

	private static String quoted(String value) {
		if (AssertionValues.NOT_AVAILABLE.equals(value)) {
			return value;
		}
		return "'" + XmlText.abbreviate(value, MAX_VALUE_LENGTH) + "'";
	}

	private static String assertionLabelOf(AssertionResultDTO assertion) {
		return isBlank(assertion.getAssertionLabel()) ? "#" + assertion.getAssertionIndex() : assertion.getAssertionLabel().trim();
	}

	private static String checkLabelOf(AssertionResultDTO assertion) {
		if (assertion.getAssertionCheckIndex() > 0 && !isBlank(assertion.getCheckName())) {
			return assertion.getCheckName().trim();
		}
		return String.valueOf(AssertionRowNames.checkNumberOf(assertion));
	}

	private static String errorDescription(String errorType) {
		switch (errorType.trim()) {
		case "COMPILE":
			return "the assertion could not be compiled";
		case "EVALUATION":
			return "the assertion could not be evaluated";
		case "NO_STATUS":
			return "the assertion returned no status";
		case "TIMEOUT":
			return "the process did not complete in time";
		case "UNSUPPORTED_LANGUAGE":
			return "the assertion language is not supported";
		case NOT_FOUND:
			return "the activity was not found in the process";
		case NOT_EXECUTED:
			return "the activity was not executed";
		case INVALID_TEST_FILE:
			return "the test file could not be read";
		default:
			return "the assertion could not be run";
		}
	}

	private static boolean isBlank(String value) {
		return value == null || value.trim().isEmpty();
	}
}
