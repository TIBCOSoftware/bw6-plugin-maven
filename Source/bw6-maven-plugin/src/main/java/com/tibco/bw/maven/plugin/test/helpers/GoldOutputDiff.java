package com.tibco.bw.maven.plugin.test.helpers;

import java.util.Iterator;
import java.util.Set;

import org.apache.maven.plugin.logging.Log;
import org.xmlunit.builder.DiffBuilder;
import org.xmlunit.diff.Comparison;
import org.xmlunit.diff.ComparisonControllers;
import org.xmlunit.diff.Diff;
import org.xmlunit.diff.Difference;

/**
 * Compares the output of a failed Activity assertion with its expected (gold) output, skipping the fields that are
 * omitted in the Gold Input file (BWCE-9093). AMBW-60033 : shared by the console, the JUnit report and the HTML
 * report.
 */
public final class GoldOutputDiff {

	private static final int MAX_VALUE_LENGTH = 200;

	private GoldOutputDiff() {
	}

	/**
	 * Describes the differences between the activity output and the gold output.
	 *
	 * @param activityOutput the activity output, may be null
	 * @param goldOutput the expected output, may be null
	 * @return one difference per line, or null when either output is not XML or no difference remains
	 */
	public static String describe(String activityOutput, String goldOutput) {
		Diff diff = diff(activityOutput, goldOutput);
		if (diff == null) {
			return null;
		}
		StringBuilder result = new StringBuilder();
		for (Difference difference : diff.getDifferences()) {
			result.append(difference.toString());
			result.append(System.lineSeparator());
		}
		// nothing left once the omitted fields are discarded: the caller prints both outputs instead
		return result.length() == 0 ? null : result.toString();
	}

	/**
	 * Describes the first difference between the activity output and the gold output on one line, for example
	 * {@code text value at /Order[1]/status[1]/text()[1]: expected 'ACCEPTED' but was 'REJECTED'}.
	 *
	 * @param activityOutput the activity output, may be null
	 * @param goldOutput the expected output, may be null
	 * @return the description, or null when either output is not XML or no difference remains
	 */
	public static String firstDifference(String activityOutput, String goldOutput) {
		Diff diff = diff(activityOutput, goldOutput);
		Iterator<Difference> differences = diff == null ? null : diff.getDifferences().iterator();
		if (differences == null || !differences.hasNext()) {
			return null;
		}
		Comparison comparison = differences.next().getComparison();
		Comparison.Detail expected = comparison.getControlDetails();
		Comparison.Detail actual = comparison.getTestDetails();
		String where = actual.getXPath() != null ? actual.getXPath() : expected.getXPath();
		return comparison.getType().getDescription() + (where != null ? " at " + where : "")
				+ ": expected '" + XmlText.abbreviate(String.valueOf(expected.getValue()), MAX_VALUE_LENGTH)
				+ "' but was '" + XmlText.abbreviate(String.valueOf(actual.getValue()), MAX_VALUE_LENGTH) + "'";
	}

	private static Diff diff(String activityOutput, String goldOutput) {
		if (activityOutput == null || !activityOutput.startsWith("<") || goldOutput == null) {
			return null;
		}
		try {
			DiffBuilder diffBuilder = DiffBuilder
					.compare(goldOutput)
					.withTest(activityOutput)
					.ignoreComments()
					.ignoreWhitespace()
					.withComparisonController(ComparisonControllers.StopWhenDifferent);

			// BWCE-9093 : keep the reported diff in step with the engine-side assertion,
			// which skips the fields the user marked as omitted in the Gold Input file.
			Set<String> omittedPaths = GoldFileOmitFilter.collectOmittedPaths(goldOutput);
			if (!omittedPaths.isEmpty()) {
				Log log = BWTestConfig.INSTANCE.getLogger();
				if (log != null) {
					log.debug("Omitting " + omittedPaths.size() + " field(s) from the Gold file comparison : " + omittedPaths);
				}
				diffBuilder = diffBuilder
						.withNodeFilter(GoldFileOmitFilter.nodeFilter(omittedPaths))
						.withAttributeFilter(GoldFileOmitFilter.attributeFilter());
			}
			return diffBuilder.build();
		} catch (Exception e) {
			return null;
		}
	}
}
