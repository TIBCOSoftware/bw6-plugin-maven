package com.tibco.bw.maven.plugin.test.dto;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlSeeAlso;
import javax.xml.bind.annotation.XmlType;

@SuppressWarnings("serial")
@XmlType
@XmlSeeAlso({AssertionResultDTO.class})
public class TestCaseResultDTO implements Serializable
{

	private String testCaseFile;
	
	@SuppressWarnings({ "rawtypes" })
	private List assertionResult = new ArrayList();
	
	private int assertions;
	
	private int assertionsRun;
	
	private int assertionFailure;
	
	private int processFailures;
	
	// AMBW-55154 : number of activity assertions; assertions/assertionsRun/assertionFailure count checks. 0 from older runtimes
	private int activityAssertions;

	// AMBW-60033 : run time of the test case; 0 / null from older runtimes
	private long durationMs;

	private String startTime;

	@XmlElement
	public String getTestCaseFile() 
	{
		return testCaseFile;
	}

	public void setTestCaseFile(String testCaseFile)
	{
		this.testCaseFile = testCaseFile;
	}

	@SuppressWarnings("rawtypes")
	@XmlElement(name="assertionResult")
	public List getAssertionResult() 
	{
		return assertionResult;
	}

	@SuppressWarnings("rawtypes")
	public void setAssertionResult(List assertionResult)
	{
		this.assertionResult = assertionResult;
	}

	@XmlElement
	public int getAssertions() 
	{
		return assertions;
	}

	public void setAssertions(int assertions)
	{
		this.assertions = assertions;
	}

	@XmlElement
	public int getAssertionsRun() 
	{
		return assertionsRun;
	}

	public void setAssertionsRun(int assertionsRun) 
	{
		this.assertionsRun = assertionsRun;
	}

	@XmlElement
	public int getAssertionFailure() 
	{
		return assertionFailure;
	}

	public void setAssertionFailure(int assertionFailure)
	{
		this.assertionFailure = assertionFailure;
	}

	@XmlElement
	public int getProcessFailures() 
	{
		return processFailures;
	}

	public void setProcessFailures(int processFailures) 
	{
		this.processFailures = processFailures;
	}
	
	
	@XmlElement
	public int getActivityAssertions() 
	{
		return activityAssertions;
	}

	public void setActivityAssertions(int activityAssertions) 
	{
		this.activityAssertions = activityAssertions;
	}

	/**
	 * @return how long the test case ran, in milliseconds; 0 when the runtime did not report it
	 */
	@XmlElement
	public long getDurationMs()
	{
		return durationMs;
	}

	/**
	 * @param durationMs see {@link #getDurationMs()}
	 */
	public void setDurationMs(long durationMs)
	{
		this.durationMs = durationMs;
	}

	/**
	 * @return local start time of the test case as {@code yyyy-MM-dd'T'HH:mm:ss}, or null when the runtime
	 *         did not report it
	 */
	@XmlElement
	public String getStartTime()
	{
		return startTime;
	}

	/**
	 * @param startTime see {@link #getStartTime()}
	 */
	public void setStartTime(String startTime)
	{
		this.startTime = startTime;
	}

}
