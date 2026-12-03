package com.tibco.bw.maven.plugin.test.dto;

import java.io.Serializable;

import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlType;

@SuppressWarnings("serial")
@XmlType
public class AssertionResultDTO implements Serializable
{

	private String instanceId;
	private String activityName;
	private String assertionStatus;
	private String message;
	private String goldInput;
	private String assertionMode;
	private String startElementNameTag;
	private String endElementNameTag;
	private String activityOutput;
	// AMBW-55154 : 0 = one result for the whole activity assertion (older runtimes), N > 0 = check N of it
	private int checkIndex;
	// AMBW-60033 : identity and values of one check. Same element names as the BW runtime copy of this DTO;
	// older runtimes do not send them, so the ints stay 0 and the strings null.
	private int assertionIndex;
	private int assertionCheckIndex;
	private String assertionLabel;
	private String checkName;
	private String expected;
	private String actual;
	private String direction;
	private String errorType;
	private int executionIndex;
	private String iteration;
	private String location;
	
	@XmlElement
	public String getInstanceId() 
	{
		return instanceId;
	}
	
	public void setInstanceId(String instanceId) 
	{
		this.instanceId = instanceId;
	}
	
	@XmlElement
	public String getActivityName() 
	{
		return activityName;
	}
	
	public void setActivityName(String activityName) 
	{
		this.activityName = activityName;
	}
	
	@XmlElement
	public String getAssertionStatus() 
	{
		return assertionStatus;
	}
	
	public void setAssertionStatus(String assertionStatus) 
	{
		this.assertionStatus = assertionStatus;
	}
	
	@XmlElement
	public String getMessage() 
	{
		return message;
	}
	
	public void setMessage(String message) 
	{
		this.message = message;
	}

	public String getGoldInput() {
		return goldInput;
	}

	public void setGoldInput(String goldInput) {
		this.goldInput = goldInput;
	}

	public String getAssertionMode() {
		return assertionMode;
	}

	public void setAssertionMode(String assertionMode) {
		this.assertionMode = assertionMode;
	}

	public String getStartElementNameTag() {
		return startElementNameTag;
	}

	public void setStartElementNameTag(String startElementNameTag) {
		this.startElementNameTag = startElementNameTag;
	}

	public String getEndElementNameTag() {
		return endElementNameTag;
	}

	public void setEndElementNameTag(String endElementNameTag) {
		this.endElementNameTag = endElementNameTag;
	}

	@XmlElement
	public String getActivityOutput() {
		return activityOutput;
	}

	public void setActivityOutput(String activityOutput) {
		this.activityOutput = activityOutput;
	}

	@XmlElement
	public int getCheckIndex() {
		return checkIndex;
	}

	public void setCheckIndex(int checkIndex) {
		this.checkIndex = checkIndex;
	}

	/**
	 * @return 1-based position of the assertion item within its activity when the activity has several
	 *         assertions, 0 otherwise
	 */
	@XmlElement
	public int getAssertionIndex() {
		return assertionIndex;
	}

	/**
	 * @param assertionIndex see {@link #getAssertionIndex()}
	 */
	public void setAssertionIndex(int assertionIndex) {
		this.assertionIndex = assertionIndex;
	}

	/**
	 * @return 1-based position of the check within its assertion when the assertion has several checks,
	 *         0 otherwise
	 */
	@XmlElement
	public int getAssertionCheckIndex() {
		return assertionCheckIndex;
	}

	/**
	 * @param assertionCheckIndex see {@link #getAssertionCheckIndex()}
	 */
	public void setAssertionCheckIndex(int assertionCheckIndex) {
		this.assertionCheckIndex = assertionCheckIndex;
	}

	/**
	 * @return label of the assertion item, or null
	 */
	@XmlElement
	public String getAssertionLabel() {
		return assertionLabel;
	}

	/**
	 * @param assertionLabel see {@link #getAssertionLabel()}
	 */
	public void setAssertionLabel(String assertionLabel) {
		this.assertionLabel = assertionLabel;
	}

	/**
	 * @return name of the check, or null
	 */
	@XmlElement
	public String getCheckName() {
		return checkName;
	}

	/**
	 * @param checkName see {@link #getCheckName()}
	 */
	public void setCheckName(String checkName) {
		this.checkName = checkName;
	}

	/**
	 * @return expected value of a failed Primitive check, or null when the runtime did not report it
	 */
	@XmlElement
	public String getExpected() {
		return expected;
	}

	/**
	 * @param expected see {@link #getExpected()}
	 */
	public void setExpected(String expected) {
		this.expected = expected;
	}

	/**
	 * @return actual value of a failed Primitive check, or null when the runtime did not report it
	 */
	@XmlElement
	public String getActual() {
		return actual;
	}

	/**
	 * @param actual see {@link #getActual()}
	 */
	public void setActual(String actual) {
		this.actual = actual;
	}

	/**
	 * @return {@code input} or {@code output}, or null when unknown
	 */
	@XmlElement
	public String getDirection() {
		return direction;
	}

	/**
	 * @param direction see {@link #getDirection()}
	 */
	public void setDirection(String direction) {
		this.direction = direction;
	}

	/**
	 * @return why the assertion could not be evaluated or was not executed (for example {@code COMPILE},
	 *         {@code EVALUATION}, {@code TIMEOUT}, {@code NOT_EXECUTED}, {@code NOT_FOUND}), or null
	 */
	@XmlElement
	public String getErrorType() {
		return errorType;
	}

	/**
	 * @param errorType see {@link #getErrorType()}
	 */
	public void setErrorType(String errorType) {
		this.errorType = errorType;
	}

	/**
	 * @return 1-based execution number of this check within the test case, 0 when not reported
	 */
	@XmlElement
	public int getExecutionIndex() {
		return executionIndex;
	}

	/**
	 * @param executionIndex see {@link #getExecutionIndex()}
	 */
	public void setExecutionIndex(int executionIndex) {
		this.executionIndex = executionIndex;
	}

	/**
	 * @return loop iteration path reported by the engine (for example {@code 2} or {@code 1.3}), or null
	 *         when the activity is not inside a loop
	 */
	@XmlElement
	public String getIteration() {
		return iteration;
	}

	/**
	 * @param iteration see {@link #getIteration()}
	 */
	public void setIteration(String iteration) {
		this.iteration = iteration;
	}

	/**
	 * @return location (activity id) of the declared assertion, or null
	 */
	@XmlElement
	public String getLocation() {
		return location;
	}

	/**
	 * @param location see {@link #getLocation()}
	 */
	public void setLocation(String location) {
		this.location = location;
	}

}
