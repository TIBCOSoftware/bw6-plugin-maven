package com.tibco.bw.maven.plugin.test.helpers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.tibco.bw.maven.plugin.test.dto.AssertionResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestCaseResultDTO;

/**
 * AMBW-60033 : the names of the result rows of one test case, shared by the console, JUnit and HTML reports.
 *
 * <pre>
 * activity [assertion label] [check name][input row] [iteration n]
 * </pre>
 *
 * The assertion label is added when the activity has several assertions, the check name when the assertion has
 * several checks, the input row label when the .bwt has several input rows (BWCE-11850), and the iteration for the
 * second and later execution of the same check (loops). A row that reports a whole activity assertion keeps the
 * bare activity name, and a row that only carries a {@code checkIndex} (AMBW-55154) keeps
 * {@code activity [check n]}, so existing test names do not change.
 */
public final class AssertionRowNames {

	/** Activity name of the row reported when a test case could not run. */
	public static final String RUNNER_ERROR_ACTIVITY = "N/A";

	private static final String UNKNOWN_ACTIVITY = "(unknown activity)";

	private static final int MAX_TOKEN_LENGTH = 64;

	private final List<AssertionResultDTO> rows = new ArrayList<>();

	private final Map<AssertionResultDTO, String> names = new IdentityHashMap<>();

	private final Map<AssertionResultDTO, String> iterations = new IdentityHashMap<>();

	private final Map<String, Integer> assertionCounts = new HashMap<>();

	private final Map<String, Integer> checkCounts = new HashMap<>();

	private final String rowLabel;

	private AssertionRowNames(TestCaseResultDTO testCase) {
		rowLabel = TestFileParser.rowLabelOf(testCase.getTestCaseFile());
		for (Object row : testCase.getAssertionResult()) {
			if (row instanceof AssertionResultDTO) {
				rows.add((AssertionResultDTO) row);
			}
		}
		countAssertionsAndChecks();
		numberRepeatedExecutions();
		for (AssertionResultDTO row : rows) {
			names.put(row, buildName(row));
		}
	}

	/**
	 * @param testCase a test case result
	 * @return the names of its rows
	 */
	public static AssertionRowNames of(TestCaseResultDTO testCase) {
		return new AssertionRowNames(testCase);
	}

	/**
	 * @return the result rows of the test case, in the order the runtime reported them
	 */
	public List<AssertionResultDTO> rows() {
		return Collections.unmodifiableList(rows);
	}

	/**
	 * @param row a row of this test case
	 * @return the report name of the row
	 */
	public String nameOf(AssertionResultDTO row) {
		return names.get(row);
	}

	/**
	 * @param row a row of this test case
	 * @return the iteration shown in the name of a repeated execution, null for the first execution
	 */
	public String iterationOf(AssertionResultDTO row) {
		return iterations.get(row);
	}

	/**
	 * @param row a row of this test case
	 * @return the number of assertions of the row's activity, 0 when the activity has a single assertion
	 */
	public int assertionCountOf(AssertionResultDTO row) {
		return assertionCounts.getOrDefault(activityOf(row), 0);
	}

	/**
	 * @param row a row of this test case
	 * @return the number of checks of the row's assertion, 0 when not known
	 */
	public int checkCountOf(AssertionResultDTO row) {
		return checkCounts.getOrDefault(checkCountKey(row), 0);
	}

	/**
	 * @param row a row of this test case
	 * @return true when the name of the row carries a check token
	 */
	public boolean showsCheck(AssertionResultDTO row) {
		if (row.getCheckIndex() <= 0 || !isExecuted(row)) {
			return false;
		}
		if (row.getAssertionCheckIndex() > 0) {
			return checkCountOf(row) >= 2;
		}
		return row.getAssertionIndex() <= 0;
	}

	/**
	 * @return the input row label of the test case, or null when its .bwt has a single input
	 */
	public String rowLabel() {
		return rowLabel;
	}

	/**
	 * @param row a row of this test case
	 * @return the number of the check shown for the row, 0 when it shows none
	 */
	public static int checkNumberOf(AssertionResultDTO row) {
		return row.getAssertionCheckIndex() > 0 ? row.getAssertionCheckIndex() : row.getCheckIndex();
	}

	/**
	 * Makes a user label usable inside a name: whitespace collapsed, brackets replaced with parentheses, at most
	 * 64 characters.
	 *
	 * @param text a label or check name
	 * @return the token
	 */
	public static String token(String text) {
		String token = text == null ? "" : text.replaceAll("\\s+", " ").trim().replace('[', '(').replace(']', ')');
		return XmlText.abbreviate(token, MAX_TOKEN_LENGTH);
	}

	private String buildName(AssertionResultDTO row) {
		String rowToken = rowLabel != null ? "[" + rowLabel + "]" : "";
		if (RUNNER_ERROR_ACTIVITY.equals(row.getActivityName())) {
			return RUNNER_ERROR_ACTIVITY + rowToken;
		}
		StringBuilder name = new StringBuilder(activityOf(row));
		boolean executed = isExecuted(row);
		if (row.getAssertionIndex() > 0 && (row.getCheckIndex() > 0 || !executed)) {
			name.append(" [").append(token(isBlank(row.getAssertionLabel()) ? "#" + row.getAssertionIndex() : row.getAssertionLabel())).append(']');
		}
		if (showsCheck(row)) {
			String check = row.getAssertionCheckIndex() > 0 && !isBlank(row.getCheckName()) ? row.getCheckName() : "check " + checkNumberOf(row);
			name.append(" [").append(token(check)).append(']');
		}
		name.append(rowToken);
		String iteration = iterations.get(row);
		if (iteration != null) {
			name.append(" [iteration ").append(iteration).append(']');
		}
		return name.toString();
	}

	private void countAssertionsAndChecks() {
		for (AssertionResultDTO row : rows) {
			max(assertionCounts, activityOf(row), row.getAssertionIndex());
			if (row.getCheckIndex() > 0) {
				max(checkCounts, checkCountKey(row), checkNumberOf(row));
			}
		}
	}

	/**
	 * A check that ran more than once (a loop) gets the iteration of its second and later executions in its name.
	 * The loop iteration reported by the engine orders the executions when every execution carries one, so the
	 * names do not depend on the completion order of a parallel loop; otherwise the execution number (or the
	 * order of the rows, for older runtimes) is used.
	 */
	private void numberRepeatedExecutions() {
		Map<String, List<AssertionResultDTO>> executions = new LinkedHashMap<>();
		for (AssertionResultDTO row : rows) {
			if (isExecuted(row)) {
				executions.computeIfAbsent(identityOf(row), key -> new ArrayList<>()).add(row);
			}
		}
		for (List<AssertionResultDTO> runs : executions.values()) {
			if (runs.size() < 2) {
				continue;
			}
			boolean byIteration = runs.stream().noneMatch(run -> isBlank(run.getIteration()));
			boolean byExecution = runs.stream().allMatch(run -> run.getExecutionIndex() > 0);
			List<AssertionResultDTO> ordered = new ArrayList<>(runs);
			if (byIteration) {
				ordered.sort((a, b) -> compareIterations(a.getIteration().trim(), b.getIteration().trim()));
			} else if (byExecution) {
				ordered.sort(Comparator.comparingInt(AssertionResultDTO::getExecutionIndex));
			}
			for (int i = 1; i < ordered.size(); i++) {
				AssertionResultDTO run = ordered.get(i);
				String label = byIteration ? run.getIteration().trim() : String.valueOf(byExecution ? run.getExecutionIndex() : i + 1);
				iterations.put(run, label);
			}
		}
	}

	/** Same check of the same activity: one result for the whole assertion, or one check of it. */
	private static String identityOf(AssertionResultDTO row) {
		String activity = activityOf(row);
		if (row.getCheckIndex() <= 0) {
			return activity + '\u0000' + "assertion";
		}
		if (row.getAssertionIndex() > 0 || row.getAssertionCheckIndex() > 0) {
			return activity + '\u0000' + row.getAssertionIndex() + '\u0000' + row.getAssertionCheckIndex();
		}
		return activity + '\u0000' + "check" + '\u0000' + row.getCheckIndex();
	}

	private static String checkCountKey(AssertionResultDTO row) {
		return activityOf(row) + '\u0000' + row.getAssertionIndex();
	}

	private static boolean isExecuted(AssertionResultDTO row) {
		return !AssertionCheckFormatter.isSkipped(row) && !RUNNER_ERROR_ACTIVITY.equals(row.getActivityName());
	}

	private static String activityOf(AssertionResultDTO row) {
		return isBlank(row.getActivityName()) ? UNKNOWN_ACTIVITY : row.getActivityName();
	}

	private static void max(Map<String, Integer> counts, String key, int value) {
		if (value > 0) {
			counts.merge(key, value, Math::max);
		}
	}

	/** Compares loop iteration paths such as {@code 2} and {@code 1.3} segment by segment, numerically. */
	static int compareIterations(String a, String b) {
		String[] left = a.split("\\.");
		String[] right = b.split("\\.");
		for (int i = 0; i < Math.min(left.length, right.length); i++) {
			int result;
			try {
				result = Long.compare(Long.parseLong(left[i].trim()), Long.parseLong(right[i].trim()));
			} catch (NumberFormatException e) {
				result = left[i].compareTo(right[i]);
			}
			if (result != 0) {
				return result;
			}
		}
		return Integer.compare(left.length, right.length);
	}

	private static boolean isBlank(String value) {
		return value == null || value.trim().isEmpty();
	}
}
