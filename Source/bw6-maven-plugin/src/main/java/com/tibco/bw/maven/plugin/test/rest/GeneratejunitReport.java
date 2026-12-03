package com.tibco.bw.maven.plugin.test.rest;

import java.io.File;

import javax.xml.bind.JAXBContext;

import org.apache.maven.plugin.logging.Log;
import org.apache.maven.plugin.logging.SystemStreamLog;

import com.tibco.bw.maven.plugin.test.dto.CompleteReportDTO;
import com.tibco.bw.maven.plugin.test.helpers.BWTestConfig;
import com.tibco.bw.maven.plugin.test.report.JUnitReportWriter;

public class GeneratejunitReport {

	/**
	 * Writes the JUnit report for the test results in {@code bwtestreport.xml}. Problems are logged, not thrown.
	 * AMBW-60033 : written by {@link JUnitReportWriter} instead of the former Velocity template, which did not
	 * escape values, used the platform encoding and could not name several checks of one activity.
	 *
	 * @param input path of {@code bwtestreport.xml}
	 * @param output path of the JUnit report
	 */
	public void genereateReport(String input, String output) {
		genereateReport(input, output, new JUnitReportWriter());
	}

	/**
	 * Writes the JUnit report for the test results in {@code bwtestreport.xml} with a configured writer, for example
	 * one that knows the engine host and the start time of the run. Problems are logged, not thrown.
	 *
	 * @param input path of {@code bwtestreport.xml}
	 * @param output path of the JUnit report
	 * @param writer the writer
	 */
	public void genereateReport(String input, String output, JUnitReportWriter writer) {
		Log log = BWTestConfig.INSTANCE.getLogger() != null ? BWTestConfig.INSTANCE.getLogger() : new SystemStreamLog();
		try {
			CompleteReportDTO report = (CompleteReportDTO) JAXBContext.newInstance(CompleteReportDTO.class)
					.createUnmarshaller().unmarshal(new File(input));
			writer.write(report, new File(output));
			log.info("Junit Report generated to : " + output);
		} catch (Exception e) {
			log.error("Could not generate the JUnit report " + output + " from " + input + " : " + e, e);
		}
	}
}
