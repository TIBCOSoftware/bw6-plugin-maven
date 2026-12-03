package com.tibco.bw.maven.plugin.test.report;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

import com.tibco.bw.maven.plugin.test.dto.AssertionResultDTO;
import com.tibco.bw.maven.plugin.test.dto.CompleteReportDTO;
import com.tibco.bw.maven.plugin.test.dto.ModuleInfoDTO;
import com.tibco.bw.maven.plugin.test.dto.TestCaseResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSetResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSuiteResultDTO;
import com.tibco.bw.maven.plugin.test.helpers.AssertionCheckFormatter;
import com.tibco.bw.maven.plugin.test.helpers.AssertionRowNames;
import com.tibco.bw.maven.plugin.test.helpers.AssertionValues;
import com.tibco.bw.maven.plugin.test.helpers.GoldOutputDiff;
import com.tibco.bw.maven.plugin.test.helpers.TestFileParser;
import com.tibco.bw.maven.plugin.test.helpers.XmlText;

/**
 * AMBW-60033 : writes {@code generatedJunitReport.xml}, the JUnit report that CI servers and the BW Studio JUnit
 * view import.
 *
 * One {@code <testsuite>} per tested process and one {@code <testcase>} per reported check, named as described in
 * {@link AssertionRowNames}. A failed check is a {@code <failure>} whose message and body show the expected and
 * actual values; an assertion that could not be evaluated, a test case that could not run and a faulted process
 * are {@code <error>}s; an assertion that was not executed is {@code <skipped>}. Names are unique within a suite and
 * the counters are computed from the test cases written. Every value is XML-escaped and the file is UTF-8.
 */
public class JUnitReportWriter {

	/** Format of the {@code timestamp} attribute and of the test case start time sent by the runtime. */
	public static final String TIMESTAMP_FORMAT = "yyyy-MM-dd'T'HH:mm:ss";

	private static final Pattern TIMESTAMP = Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}");

	private static final String PLUGIN_POM_PROPERTIES = "/META-INF/maven/com.tibco.plugins/bw6-maven-plugin/pom.properties";

	private static final String PROCESS_FAULT_NAME = "(process fault)";

	private static final int MAX_VALUE_LENGTH = 2048;

	private static final int MAX_MESSAGE_LENGTH = 1000;

	private String hostname = "localhost";

	private String defaultTimestamp;

	private String pluginVersion = readPluginVersion();

	/**
	 * @param hostname host of the BW engine that ran the tests; {@code localhost} by default
	 */
	public void setHostname(String hostname) {
		this.hostname = hostname;
	}

	/**
	 * @param timestamp suite timestamp ({@link #TIMESTAMP_FORMAT}) used when the runtime does not report the start
	 *        time of its test cases; the time of writing by default
	 */
	public void setDefaultTimestamp(String timestamp) {
		this.defaultTimestamp = timestamp;
	}

	/**
	 * @param version version reported in the {@code bw6-maven-plugin.version} property, null for none
	 */
	public void setPluginVersion(String version) {
		this.pluginVersion = version;
	}

	/**
	 * @return the current local time as {@link #TIMESTAMP_FORMAT}
	 */
	public static String currentTimestamp() {
		return LocalDateTime.now().format(DateTimeFormatter.ofPattern(TIMESTAMP_FORMAT, Locale.ROOT));
	}

	/**
	 * Writes the report to a file, UTF-8 encoded.
	 *
	 * @param report the test results
	 * @param output the report file
	 * @throws IOException when the file cannot be written
	 */
	public void write(CompleteReportDTO report, File output) throws IOException {
		try (Writer writer = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(output), StandardCharsets.UTF_8))) {
			write(report, writer);
		}
	}

	/**
	 * Writes the report.
	 *
	 * @param report the test results
	 * @param writer the target; its encoding must be UTF-8
	 * @throws IOException when writing fails
	 */
	public void write(CompleteReportDTO report, Writer writer) throws IOException {
		StringBuilder xml = new StringBuilder(8192);
		xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<testsuites>\n");
		int id = 0;
		for (Object module : report.getModuleResult()) {
			if (module instanceof TestSuiteResultDTO) {
				for (Object testSet : ((TestSuiteResultDTO) module).getTestSetResult()) {
					if (testSet instanceof TestSetResultDTO) {
						appendSuite(xml, ((TestSuiteResultDTO) module).getModuleInfo(), (TestSetResultDTO) testSet, id++);
					}
				}
			}
		}
		xml.append("</testsuites>\n");
		writer.write(xml.toString());
	}

	private void appendSuite(StringBuilder xml, ModuleInfoDTO module, TestSetResultDTO testSet, int id) {
		String process = testSet.getProcessName() == null ? "" : testSet.getProcessName();
		List<Case> cases = new ArrayList<>();
		List<String> systemOut = new ArrayList<>();
		Set<String> files = new LinkedHashSet<>();
		Set<String> inputRows = new LinkedHashSet<>();
		long durationMs = 0;
		String timestamp = null;
		int activityAssertions = 0;
		for (Object item : testSet.getTestCaseResult()) {
			if (!(item instanceof TestCaseResultDTO)) {
				continue;
			}
			TestCaseResultDTO testCase = (TestCaseResultDTO) item;
			files.add(String.valueOf(TestFileParser.stripRowLabel(testCase.getTestCaseFile())));
			String rowLabel = TestFileParser.rowLabelOf(testCase.getTestCaseFile());
			if (rowLabel != null) {
				inputRows.add(rowLabel);
			}
			durationMs += Math.max(0, testCase.getDurationMs());
			String start = testCase.getStartTime() == null ? null : testCase.getStartTime().trim();
			if (start != null && start.length() >= 19 && TIMESTAMP.matcher(start.substring(0, 19)).matches()
					&& (timestamp == null || start.substring(0, 19).compareTo(timestamp) < 0)) {
				timestamp = start.substring(0, 19);
			}
			activityAssertions = AssertionCheckFormatter.sumActivityAssertions(activityAssertions, testCase.getActivityAssertions());
			systemOut.add(addCases(cases, process, testCase));
		}
		makeNamesUnique(cases);

		int failures = 0;
		int errors = 0;
		int skipped = 0;
		for (Case testCase : cases) {
			failures += "failure".equals(testCase.element) ? 1 : 0;
			errors += "error".equals(testCase.element) ? 1 : 0;
			skipped += "skipped".equals(testCase.element) ? 1 : 0;
		}
		int dot = process.lastIndexOf('.');
		xml.append("\t<testsuite name=\"").append(XmlText.attribute(dot >= 0 ? process.substring(dot + 1) : process)).append('"');
		if (dot > 0) {
			xml.append(" package=\"").append(XmlText.attribute(process.substring(0, dot))).append('"');
		}
		xml.append(" id=\"").append(id).append('"');
		xml.append(" hostname=\"").append(XmlText.attribute(hostname == null || hostname.isEmpty() ? "localhost" : hostname)).append('"');
		xml.append(" timestamp=\"").append(timestamp != null ? timestamp : defaultTimestamp != null ? defaultTimestamp : currentTimestamp()).append('"');
		xml.append(" tests=\"").append(cases.size()).append('"');
		xml.append(" failures=\"").append(failures).append('"');
		// legacy name of the failures attribute, kept for one release for readers of the previous report
		xml.append(" failure=\"").append(failures).append('"');
		xml.append(" errors=\"").append(errors).append('"');
		xml.append(" skipped=\"").append(skipped).append('"');
		xml.append(" time=\"").append(seconds(durationMs)).append("\">\n");

		xml.append("\t\t<properties>\n");
		appendProperty(xml, "bw.process", process);
		if (module != null && module.getModuleName() != null) {
			appendProperty(xml, "bw.module", module.getModuleName() + (module.getModuleVersion() != null ? " " + module.getModuleVersion() : ""));
		}
		appendProperty(xml, "bw.testFile", String.join(", ", files));
		if (!inputRows.isEmpty()) {
			appendProperty(xml, "bw.inputRows", String.join(", ", inputRows));
		}
		if (activityAssertions > 0) {
			appendProperty(xml, "bw.activityAssertions", String.valueOf(activityAssertions));
		}
		if (pluginVersion != null) {
			appendProperty(xml, "bw6-maven-plugin.version", pluginVersion);
		}
		xml.append("\t\t</properties>\n");

		for (Case testCase : cases) {
			xml.append("\t\t<testcase name=\"").append(XmlText.attribute(testCase.name))
					.append("\" classname=\"").append(XmlText.attribute(process)).append("\" time=\"0\"");
			if (testCase.element == null) {
				xml.append("/>\n");
				continue;
			}
			xml.append(">\n\t\t\t<").append(testCase.element).append(" message=\"")
					.append(XmlText.attribute(XmlText.abbreviate(testCase.message, MAX_MESSAGE_LENGTH))).append('"');
			if (testCase.type != null) {
				xml.append(" type=\"").append(XmlText.attribute(testCase.type)).append('"');
			}
			xml.append('>').append(XmlText.text(testCase.body)).append("</").append(testCase.element).append(">\n");
			xml.append("\t\t</testcase>\n");
		}
		xml.append("\t\t<system-out>").append(XmlText.text(String.join("\n", systemOut))).append("</system-out>\n");
		xml.append("\t\t<system-err></system-err>\n");
		xml.append("\t</testsuite>\n");
	}

	/**
	 * Adds the test cases of one test case result (one .bwt input row) and returns its summary line.
	 */
	private String addCases(List<Case> cases, String process, TestCaseResultDTO testCase) {
		AssertionRowNames names = AssertionRowNames.of(testCase);
		int passed = 0;
		int failed = 0;
		int errors = 0;
		int skipped = 0;
		boolean runnerError = false;
		String job = null;
		for (AssertionResultDTO row : names.rows()) {
			String name = names.nameOf(row);
			if (AssertionCheckFormatter.isPassed(row)) {
				passed++;
				cases.add(new Case(name, null, null, null, null));
			} else if (AssertionCheckFormatter.isSkipped(row)) {
				skipped++;
				cases.add(new Case(name, "skipped", null, AssertionCheckFormatter.skipReason(row), skippedBody(process, testCase, row)));
			} else if (AssertionCheckFormatter.isError(row)) {
				errors++;
				runnerError |= AssertionCheckFormatter.isRunnerError(row);
				String type = isBlank(row.getErrorType()) ? "processFailures" : row.getErrorType().trim();
				cases.add(new Case(name, "error", type, oneLine(AssertionCheckFormatter.failureReason(row)), errorBody(process, testCase, names, row)));
			} else {
				failed++;
				String type = isBlank(row.getAssertionMode()) ? AssertionCheckFormatter.MODE_PRIMITIVE : row.getAssertionMode().trim();
				String message = oneLine(AssertionCheckFormatter.failureSummary(row));
				if (names.iterationOf(row) != null) {
					message = message + " (iteration " + names.iterationOf(row) + ")";
				}
				cases.add(new Case(name, "failure", type, message, failureBody(process, testCase, names, row)));
			}
			if (job == null && !isBlank(row.getInstanceId()) && !AssertionRowNames.RUNNER_ERROR_ACTIVITY.equals(row.getInstanceId())) {
				job = row.getInstanceId().trim();
			}
		}
		if (testCase.getProcessFailures() > 0 && !runnerError) {
			errors++;
			String rowToken = names.rowLabel() != null ? "[" + names.rowLabel() + "]" : "";
			cases.add(new Case(PROCESS_FAULT_NAME + rowToken, "error", "ProcessFault", "the process instance faulted", processFaultBody(testCase)));
		}
		StringBuilder summary = new StringBuilder(String.valueOf(testCase.getTestCaseFile())).append(": ");
		if (job != null) {
			summary.append("job ").append(job).append("; ");
		}
		summary.append(passed + failed).append(passed + failed == 1 ? " result (" : " results (")
				.append(passed).append(" passed, ").append(failed).append(" failed)");
		summary.append(", ").append(errors).append(errors == 1 ? " error" : " errors");
		summary.append(", ").append(skipped).append(" not executed");
		if (testCase.getProcessFailures() > 0) {
			summary.append(", ").append(testCase.getProcessFailures()).append(" process failure").append(testCase.getProcessFailures() == 1 ? "" : "s");
		}
		return summary.toString();
	}

	private static String failureBody(String process, TestCaseResultDTO testCase, AssertionRowNames names, AssertionResultDTO row) {
		StringBuilder body = new StringBuilder();
		line(body, "Activity ", row.getActivityName() + " (process " + process + ")");
		String assertion = assertionDescription(names, row);
		if (assertion != null) {
			line(body, "Assertion", assertion);
		}
		if (names.showsCheck(row)) {
			line(body, "Check    ", checkDescription(names, row));
		} else if (!isBlank(row.getCheckName())) {
			line(body, "Check    ", row.getCheckName().trim());
		}
		String expected = AssertionValues.expected(row);
		String actual = AssertionValues.actual(row);
		line(body, "Expected ", XmlText.abbreviate(expected, MAX_VALUE_LENGTH));
		line(body, "Actual   ", XmlText.abbreviate(actual, MAX_VALUE_LENGTH));
		if (!AssertionCheckFormatter.comparesValues(row)) {
			String difference = GoldOutputDiff.firstDifference(row.getActivityOutput(), row.getGoldInput());
			if (difference != null) {
				line(body, "Mismatch ", difference);
			}
		} else if (AssertionValues.NOT_AVAILABLE.equals(actual) && !isBlank(row.getActivityOutput())) {
			line(body, "Output   ", XmlText.abbreviate(row.getActivityOutput(), MAX_VALUE_LENGTH));
		}
		String iteration = !isBlank(row.getIteration()) ? row.getIteration().trim() : names.iterationOf(row);
		if (iteration != null) {
			line(body, "Iteration", iteration);
		}
		testFileLine(body, testCase);
		if (!isBlank(row.getInstanceId())) {
			line(body, "Job      ", row.getInstanceId().trim());
		}
		if (!isBlank(row.getMessage())) {
			line(body, "Message  ", row.getMessage().trim());
		}
		return body.toString().trim();
	}

	private static String errorBody(String process, TestCaseResultDTO testCase, AssertionRowNames names, AssertionResultDTO row) {
		StringBuilder body = new StringBuilder();
		if (!AssertionCheckFormatter.isRunnerError(row)) {
			line(body, "Activity ", row.getActivityName() + " (process " + process + ")");
			String assertion = assertionDescription(names, row);
			if (assertion != null) {
				line(body, "Assertion", assertion);
			}
		}
		line(body, "Error    ", AssertionCheckFormatter.failureReason(row));
		testFileLine(body, testCase);
		if (!isBlank(row.getInstanceId()) && !AssertionRowNames.RUNNER_ERROR_ACTIVITY.equals(row.getInstanceId())) {
			line(body, "Job      ", row.getInstanceId().trim());
		}
		return body.toString().trim();
	}

	private static String skippedBody(String process, TestCaseResultDTO testCase, AssertionResultDTO row) {
		StringBuilder body = new StringBuilder();
		String activity = row.getActivityName();
		if (AssertionCheckFormatter.NOT_FOUND.equals(row.getErrorType())) {
			body.append(activity).append(" was not found in process ").append(process)
					.append(isBlank(row.getLocation()) ? "" : " (activity id " + row.getLocation().trim() + ")")
					.append(", so its assertion was not evaluated. Save the test file again in BW Studio if the activity was renamed, removed or re-created.\n");
		} else if (isBlank(row.getErrorType()) || AssertionCheckFormatter.NOT_EXECUTED.equals(row.getErrorType())) {
			body.append(activity)
					.append(" did not run (branch not taken or the job ended before reaching it), so its assertion was not evaluated.\n");
		} else {
			body.append("The assertion of ").append(activity).append(" was not evaluated (").append(row.getErrorType().trim()).append(").\n");
		}
		testFileLine(body, testCase);
		return body.toString().trim();
	}

	private static String processFaultBody(TestCaseResultDTO testCase) {
		StringBuilder body = new StringBuilder();
		body.append("The job faulted (").append(testCase.getProcessFailures()).append(" process failure")
				.append(testCase.getProcessFailures() == 1 ? "" : "s")
				.append(" reported), so the assertions of activities after the fault were not evaluated. See the BW engine log for the fault.\n");
		testFileLine(body, testCase);
		return body.toString().trim();
	}

	/** "order fields (assertion 1 of 2, output, Primitive)", "Primitive, input" or null. */
	private static String assertionDescription(AssertionRowNames names, AssertionResultDTO row) {
		List<String> details = new ArrayList<>();
		if (row.getAssertionIndex() > 0) {
			int count = names.assertionCountOf(row);
			details.add("assertion " + row.getAssertionIndex() + (count > 0 ? " of " + count : ""));
		}
		if (!isBlank(row.getDirection())) {
			details.add(row.getDirection().trim());
		}
		if (!isBlank(row.getAssertionMode())) {
			details.add(row.getAssertionMode().trim());
		}
		if (row.getAssertionIndex() > 0) {
			String label = isBlank(row.getAssertionLabel()) ? "#" + row.getAssertionIndex() : row.getAssertionLabel().trim();
			return label + " (" + String.join(", ", details) + ")";
		}
		return details.isEmpty() ? null : String.join(", ", details);
	}

	/** "currency (check 2 of 3)". */
	private static String checkDescription(AssertionRowNames names, AssertionResultDTO row) {
		int number = AssertionRowNames.checkNumberOf(row);
		int count = names.checkCountOf(row);
		String name = row.getAssertionCheckIndex() > 0 && !isBlank(row.getCheckName()) ? row.getCheckName().trim() : "check " + number;
		return name + " (check " + number + (count > 0 ? " of " + count : "") + ")";
	}

	private static void testFileLine(StringBuilder body, TestCaseResultDTO testCase) {
		String file = TestFileParser.stripRowLabel(testCase.getTestCaseFile());
		String rowLabel = TestFileParser.rowLabelOf(testCase.getTestCaseFile());
		if (rowLabel != null) {
			line(body, "Input row", rowLabel + " (" + file + ")");
		} else {
			line(body, "Test file", String.valueOf(file));
		}
	}

	private static void line(StringBuilder body, String label, String value) {
		body.append(label).append(": ").append(value).append('\n');
	}

	private static void appendProperty(StringBuilder xml, String name, String value) {
		xml.append("\t\t\t<property name=\"").append(XmlText.attribute(name)).append("\" value=\"").append(XmlText.attribute(value)).append("\"/>\n");
	}

	/**
	 * Same names in one suite would be merged or overwritten by CI servers: a repeated name gets " [dup n]".
	 */
	private static void makeNamesUnique(List<Case> cases) {
		Set<String> used = new HashSet<>();
		for (Case testCase : cases) {
			if (used.add(testCase.name)) {
				continue;
			}
			int n = 2;
			String name;
			do {
				name = testCase.name + " [dup " + n++ + "]";
			} while (!used.add(name));
			testCase.name = name;
		}
	}

	private static String seconds(long millis) {
		// Locale.ROOT : a decimal comma ("2,314") is read as 2314 s by Jenkins and rejected by the JUnit schemas
		return String.format(Locale.ROOT, "%.3f", millis / 1000.0);
	}

	private static String oneLine(String text) {
		return text == null ? "" : text.replaceAll("\\s*[\\r\\n]+\\s*", " ").trim();
	}

	private static boolean isBlank(String value) {
		return value == null || value.trim().isEmpty();
	}

	private static String readPluginVersion() {
		try (InputStream in = JUnitReportWriter.class.getResourceAsStream(PLUGIN_POM_PROPERTIES)) {
			if (in == null) {
				return null;
			}
			Properties properties = new Properties();
			properties.load(in);
			return properties.getProperty("version");
		} catch (IOException e) {
			return null;
		}
	}

	/** One {@code <testcase>}: element null for a passed check, else failure, error or skipped. */
	private static final class Case {

		private String name;

		private final String element;

		private final String type;

		private final String message;

		private final String body;

		private Case(String name, String element, String type, String message, String body) {
			this.name = name;
			this.element = element;
			this.type = type;
			this.message = message;
			this.body = body;
		}
	}
}
