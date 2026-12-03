package com.tibco.bw.maven.plugin.test.dto;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;
import javax.xml.bind.annotation.XmlSeeAlso;

@SuppressWarnings("serial")
@XmlRootElement
@XmlSeeAlso({TestSetDTO.class}) 
public class TestSuiteDTO implements Serializable
{
	/**
	 * AMBW-60033 : report contract of this plugin. 2 = the runtime may send one result row per check, with
	 * the assertion and check identity and the expected and actual values, plus a {@code skipped} row per
	 * declared assertion that was not executed. Older plugins send nothing (0).
	 */
	public static final int REPORT_CONTRACT = 2;

	@SuppressWarnings("rawtypes")
	private List testSetList = new ArrayList();

	private ModuleInfoDTO moduleInfo;
	
	private boolean showFailureDetails;

	private int reportContract;

	private Boolean reportChecks;

	
	@SuppressWarnings("rawtypes")
	@XmlElement(name="testSetList")
	public List getTestSetList() 
	{
		return testSetList;
	}

	@SuppressWarnings("rawtypes")
	public void setTestSetList(List testSetList) 
	{
		this.testSetList = testSetList;
	}

	@XmlElement
	public ModuleInfoDTO getModuleInfo() 
	{
		return moduleInfo;
	}

	public void setModuleInfo(ModuleInfoDTO moduleInfo) 
	{
		this.moduleInfo = moduleInfo;
	}
	
	@XmlElement (name = "showFailureDetails")
	public boolean isShowFailureDetails() {
		return showFailureDetails;
	}

	public void setShowFailureDetails(boolean showFailureDetails) {
		this.showFailureDetails = showFailureDetails;
	}

	/**
	 * @return report contract the plugin understands, see {@link #REPORT_CONTRACT}; 0 = not sent
	 */
	@XmlElement
	public int getReportContract() {
		return reportContract;
	}

	/**
	 * @param reportContract see {@link #getReportContract()}
	 */
	public void setReportContract(int reportContract) {
		this.reportContract = reportContract;
	}

	/**
	 * @return true for one result row per check, false for one row per activity assertion, null to let the
	 *         runtime decide
	 */
	@XmlElement
	public Boolean getReportChecks() {
		return reportChecks;
	}

	/**
	 * @param reportChecks see {@link #getReportChecks()}
	 */
	public void setReportChecks(Boolean reportChecks) {
		this.reportChecks = reportChecks;
	}

}
