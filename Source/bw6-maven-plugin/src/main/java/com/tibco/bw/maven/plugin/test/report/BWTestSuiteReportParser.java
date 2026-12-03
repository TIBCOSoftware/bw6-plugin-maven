package com.tibco.bw.maven.plugin.test.report;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.tibco.bw.maven.plugin.test.dto.AssertionResultDTO;
import com.tibco.bw.maven.plugin.test.dto.BWTestSuiteDTO;
import com.tibco.bw.maven.plugin.test.dto.CompleteReportDTO;
import com.tibco.bw.maven.plugin.test.dto.TestCaseResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSetResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSuiteResultDTO;
import com.tibco.bw.maven.plugin.test.helpers.BWTestConfig;
import com.tibco.bw.maven.plugin.test.helpers.AssertionCheckFormatter;
import com.tibco.bw.maven.plugin.test.helpers.AssertionRowNames;
import com.tibco.bw.maven.plugin.test.helpers.AssertionValues;
import com.tibco.bw.maven.plugin.test.helpers.GoldOutputDiff;
import com.tibco.bw.maven.plugin.test.helpers.TestFileParser;

public class BWTestSuiteReportParser 
{
	
	 private static DecimalFormat format = new DecimalFormat("#.##");


	private CompleteReportDTO completeResult ;
	private Summary summary;
	private boolean showFailureDetails = false;
	private Map<String, PackageTestDetails> packageMap = new HashMap<>();
	private Map<String, TestSuiteDetails> testSuiteMap = new HashMap<>();
	private Map<String, String> testCaseWithProcessMap = new HashMap<>();
	
	public BWTestSuiteReportParser( CompleteReportDTO result )
	{
		this.completeResult = result;
		summary = new Summary();
		if(null != BWTestConfig.INSTANCE.getTestSuiteName() && !BWTestConfig.INSTANCE.getTestSuiteName().isEmpty()){
			parseTestSuiteWise();
		}
		else{
			parse();
		}
		
	}
	
	public Map<String, String> getTestCaseWithProcessMap() {
		return testCaseWithProcessMap;
	}
	
	public void setTestCaseWithProcessMap(Map<String, String> testCaseWithProcessMap) {
		this.testCaseWithProcessMap = testCaseWithProcessMap;
	}
	
	
	public Map<String, PackageTestDetails> getPackageMap() 
	{
		return packageMap;
	}

	public void setPackageMap(Map<String, PackageTestDetails> packageMap) 
	{
		this.packageMap = packageMap;
	}

	
	public Map<String, TestSuiteDetails> getTestSuiteMap() 
	{
		return testSuiteMap;
	}

	public void setTestSuiteMap(Map<String, TestSuiteDetails> testSuiteMap) 
	{
		this.testSuiteMap = testSuiteMap;
	}
	
	private void parse()
	{
		
		for( int count = 0 ; count < completeResult.getModuleResult().size() ; count++ )
		{
			TestSuiteResultDTO result = (TestSuiteResultDTO) completeResult.getModuleResult().get( count );
			
			setShowFailureDetails( TestFileParser.INSTANCE.getshowFailureDetails());
		
			for( int i =0 ; i < result.getTestSetResult().size() ; i++ )
			{
				TestSetResultDTO testset = (TestSetResultDTO) result.getTestSetResult().get( i );
	
				String testPackage = testset.getPackageName();
	
				PackageTestDetails packageDetails = null;
				
				if( packageMap.containsKey(testPackage) )
				{
					packageDetails = packageMap.get(testPackage);
				}
				else
				{
					packageDetails = new PackageTestDetails();
					packageDetails.setModuleName( result.getModuleInfo().getModuleName() );
					packageDetails.setPackageName(testPackage);
					packageMap.put(testPackage, packageDetails);
				}
				
				
				ProcessTestDetails processDetails = null;
				
				for( ProcessTestDetails tempProcess : packageDetails.getProcessDetails() )
				{
					if( tempProcess.getProcessName().equals( testset.getProcessName() ))
					{
						processDetails = tempProcess;
						break;
					}
					
				}
					
				if( processDetails == null )
				{
					processDetails = new ProcessTestDetails();
					processDetails.setProcessName( testset.getProcessName() );
					packageDetails.getProcessDetails().add(processDetails);
				}
				
				
				
				for( int j = 0 ; j < testset.getTestCaseResult().size() ; j++ )
				{
					TestCaseResultDTO testcase = (TestCaseResultDTO) testset.getTestCaseResult().get( j );
					
					ProcessFileTestDetails fileDetails = new ProcessFileTestDetails();
					fileDetails.setFileName( testcase.getTestCaseFile() );
					// AMBW-60033 : every row with a verdict (it used to be the passed ones only), and the skipped ones
					fileDetails.setTotalAssertions( AssertionCheckFormatter.executedAssertions(testcase));
					fileDetails.setSkipped( AssertionCheckFormatter.skippedAssertions(testcase));
					
					processDetails.getFileTestDetails().add(fileDetails);
					
					AssertionRowNames names = AssertionRowNames.of(testcase);
					for( AssertionResultDTO aresult : names.rows() )
					{
						if( AssertionCheckFormatter.isSkipped(aresult))
						{
							fileDetails.addSkippedAssertion(names.nameOf(aresult));
						}
						else if( AssertionCheckFormatter.isFailed(aresult))
						{
							StringBuilder assertionFailureDataBuilder = new StringBuilder();
							fileDetails.addAssertionFailure(names.nameOf(aresult));
							if (!AssertionCheckFormatter.isRunnerError(aresult)) {
								assertionFailureDataBuilder.append(" Assertion Failed For Activity with name "+AssertionCheckFormatter.activityLabel(aresult));
								assertionFailureDataBuilder.append(" [Reason] - "+AssertionCheckFormatter.failureReason(aresult));
								appendValues(assertionFailureDataBuilder, aresult);
							}
							else {
								assertionFailureDataBuilder.append(" Assertion Failed For Process ");
								assertionFailureDataBuilder.append(" [Reason] - "+AssertionCheckFormatter.failureReason(aresult));
							}
							fileDetails.addFailureData(assertionFailureDataBuilder.toString());
							
						}
					}
					
					processDetails.incrementTotalTests();
					packageDetails.incrementTotalTests();
					processDetails.addSkipped(fileDetails.getSkipped());
					packageDetails.addSkipped(fileDetails.getSkipped());
					
					if( testcase.getAssertionFailure() > 0 )
					{
						processDetails.incrementFailures();
						packageDetails.incrementFailures();
						fileDetails.incrementFailures();
					}
					else if(testcase.getProcessFailures()>0){
						processDetails.incrementErrors();
						packageDetails.incrementErrors();
						fileDetails.incrementErrors();
					}
				}
			}
		}
	}
	
	
	private void parseTestSuiteWise()
	{
		
		for( int count = 0 ; count < completeResult.getModuleResult().size() ; count++ )
		{
			TestSuiteResultDTO result = (TestSuiteResultDTO) completeResult.getModuleResult().get( count );
			
			setShowFailureDetails( TestFileParser.INSTANCE.getshowFailureDetails());
		
			for( int i =0 ; i < result.getBWTestSuite().size() ; i++ )
			{
				BWTestSuiteDTO testsuite = (BWTestSuiteDTO) result.getBWTestSuite().get( i );
				
				if( testCaseWithProcessMap.isEmpty()){
					testCaseWithProcessMap.putAll(testsuite.getTestCaseWithProcessNameMap());
				}
				
				String suiteName = testsuite.getTestSuiteName();
				
				TestSuiteDetails testSuiteDetails = null;
				
				
				if( testSuiteMap.containsKey(suiteName) )
				{
					testSuiteDetails = testSuiteMap.get(suiteName);
				}
				else
				{
					testSuiteDetails = new TestSuiteDetails();
					testSuiteDetails.setModuleName( result.getModuleInfo().getModuleName() );
					testSuiteDetails.setTestSuiteName(suiteName);
					testSuiteMap.put(suiteName, testSuiteDetails);
					
				}
				
				
				ProcessTestDetails processDetails = null;

				for( ProcessTestDetails tempProcess : testSuiteDetails.getProcessDetails() )
				{
					if( tempProcess.getSuiteName().equals( testsuite.getTestSuiteName() ))
					{
						processDetails = tempProcess;
						break;
					}
					
				}
				if( processDetails == null )
				{
					processDetails = new ProcessTestDetails();
					processDetails.setSuiteName( testsuite.getTestSuiteName() );
					testSuiteDetails.getProcessDetails().add(processDetails);
				}
				@SuppressWarnings("unchecked")
				List<TestCaseResultDTO> testCaseList = testsuite
						.getTestCaseList();
				
				for (TestCaseResultDTO testCase :testCaseList) {
				{
					
					
					ProcessFileTestDetails fileDetails = new ProcessFileTestDetails();
					fileDetails.setFileName( testCase.getTestCaseFile() );
					fileDetails.setTotalAssertions( AssertionCheckFormatter.executedAssertions(testCase));
					fileDetails.setSkipped( AssertionCheckFormatter.skippedAssertions(testCase));
					
					processDetails.getFileTestDetails().add(fileDetails);
					
					AssertionRowNames names = AssertionRowNames.of(testCase);
					for( AssertionResultDTO aresult : names.rows() )
					{
						if( AssertionCheckFormatter.isSkipped(aresult))
						{
							fileDetails.addSkippedAssertion(names.nameOf(aresult));
						}
						else if( AssertionCheckFormatter.isFailed(aresult))
						{
							StringBuilder assertionFailureDataBuilder = new StringBuilder();
							fileDetails.addAssertionFailure(names.nameOf(aresult));
							assertionFailureDataBuilder.append(" Assertion Failed For Activity with name "+AssertionCheckFormatter.activityLabel(aresult));
							assertionFailureDataBuilder.append(" in Sub-Process ["+ testsuite.getTestCaseWithProcessNameMap().get(TestFileParser.stripRowLabel(testCase.getTestCaseFile())) + "]");
							assertionFailureDataBuilder.append(" in Test Suite ["+ testsuite.getTestSuiteName() + "]");
							assertionFailureDataBuilder.append(" [Reason] - "+AssertionCheckFormatter.failureReason(aresult));
							appendValues(assertionFailureDataBuilder, aresult);
							fileDetails.addFailureData(assertionFailureDataBuilder.toString());
							
						}
					}
					
					processDetails.incrementTotalTests();
					testSuiteDetails.incrementTotalTests();
					processDetails.addSkipped(fileDetails.getSkipped());
					testSuiteDetails.addSkipped(fileDetails.getSkipped());
					
					if( testCase.getAssertionFailure() > 0 )
					{
						processDetails.incrementFailures();
						testSuiteDetails.incrementFailures();
						fileDetails.incrementFailures();
					}
					else if(testCase.getProcessFailures()>0){
						processDetails.incrementErrors();
						testSuiteDetails.incrementErrors();
						fileDetails.incrementErrors();
					}
				}
			}
		}
	}
	}
	
	
	/**
	 * AMBW-60033 : the expected and actual values of a failed check, or the activity output and the expected output
	 * of a failed Activity or Gold file assertion with their first difference.
	 */
	private static void appendValues( StringBuilder builder , AssertionResultDTO aresult )
	{
		if (AssertionCheckFormatter.isError(aresult)) {
			return;
		}
		if (AssertionCheckFormatter.comparesValues(aresult)) {
			builder.append(" [Expected:  "+AssertionValues.expected(aresult)+"]");
			builder.append(" [Actual:  "+AssertionValues.actual(aresult)+"]");
			return;
		}
		String difference = GoldOutputDiff.firstDifference(aresult.getActivityOutput(), aresult.getGoldInput());
		if (difference != null) {
			builder.append(" [Mismatch:  "+difference+"]");
		}
		builder.append(" [Activity Output:  "+aresult.getActivityOutput()+"]");
		builder.append(" [Gold Output:  "+aresult.getGoldInput()+"]");
	}
	
	public Summary getSummary() 
	{
		return summary;
	}



	public void setSummary(Summary summary) 
	{
		this.summary = summary;
	}


	public boolean isShowFailureDetails() {
		return showFailureDetails;
	}

	public void setShowFailureDetails(boolean showFailureDetails) {
		this.showFailureDetails = showFailureDetails;
	}


	public class PackageTestDetails
	{
		private String moduleName;
		private String packageName;
		private int totalTests;
		private int errors;
		private int failures;
		private int skipped;
		
		private List<ProcessTestDetails> processDetails = new ArrayList<>();
		
		public String getPackageName() 
		{
			return packageName;
		}
		public String getModuleName() 
		{
			return moduleName;
		}
		public void setModuleName(String moduleName) 
		{
			this.moduleName = moduleName;
		}
		public void setPackageName(String packageName) 
		{
			this.packageName = packageName;
		}
		public int getTotalTests() 
		{
			return totalTests;
		}
		public void incrementTotalTests() 
		{
			this.totalTests++;
		}
		public int getErrors() 
		{
			return errors;
		}
		public void incrementErrors()
		{
			this.errors++;
		}
		public int getFailures()
		{
			return failures;
		}
		public void incrementFailures()
		{
			this.failures++;
		}
		public int getSkipped() {
			return skipped;
		}
		public void incrementSkipped()
		{
			this.skipped++ ;
		}
		/**
		 * @param assertions number of assertions of a test case that were not executed
		 */
		public void addSkipped(int assertions)
		{
			this.skipped += assertions;
		}
		public String getSuccessRate() 
		{
			float success = 0;
			
			if( failures == 0 && errors == 0)
			{
				success = 1 * 100;
			}
			else if(errors == totalTests){
				success = 0;
			}
			else if( failures == totalTests )
			{
				success = 0;
			}
			else 
			{
				success = ((float)(totalTests - failures - errors) /(float) totalTests) * 100;
			}
			return String.valueOf( format.format(success) );


		}
		public List<ProcessTestDetails> getProcessDetails() 
		{
			return processDetails;
		}
		public void setProcessDetails(List<ProcessTestDetails> map) 
		{
			this.processDetails = map;
		}
		
		
	}
	
	
	public class TestSuiteDetails
	{
		private String moduleName;
		private String testSuiteName;
		private int totalTests;
		private int errors;
		private int failures;
		private int skipped;
		
		private List<ProcessTestDetails> processDetails = new ArrayList<>();
		
		public String getTestSuiteName() {
			return testSuiteName;
		}
		public void setTestSuiteName(String testSuiteName) {
			this.testSuiteName = testSuiteName;
		}
		public String getModuleName() 
		{
			return moduleName;
		}
		public void setModuleName(String moduleName) 
		{
			this.moduleName = moduleName;
		}
		
		public int getTotalTests() 
		{
			return totalTests;
		}
		public void incrementTotalTests() 
		{
			this.totalTests++;
		}
		public int getErrors() 
		{
			return errors;
		}
		public void incrementErrors()
		{
			this.errors++;
		}
		public int getFailures()
		{
			return failures;
		}
		public void incrementFailures()
		{
			this.failures++;
		}
		public int getSkipped() {
			return skipped;
		}
		public void incrementSkipped()
		{
			this.skipped++ ;
		}
		/**
		 * @param assertions number of assertions of a test case that were not executed
		 */
		public void addSkipped(int assertions)
		{
			this.skipped += assertions;
		}
		public String getSuccessRate() 
		{
			float success = 0;
			
			if( failures == 0 && errors == 0)
			{
				success = 1 * 100;
			}
			else if(errors == totalTests){
				success = 0;
			}
			else if( failures == totalTests )
			{
				success = 0;
			}
			else 
			{
				success = ((float)(totalTests - failures - errors) /(float) totalTests) * 100;
			}
			return String.valueOf( format.format(success) );


		}
		public List<ProcessTestDetails> getProcessDetails() 
		{
			return processDetails;
		}
		public void setProcessDetails(List<ProcessTestDetails> map) 
		{
			this.processDetails = map;
		}
		
	}
	
	public class ProcessTestDetails
	{
		private String processName;
		private String suiteName;
		private int totalTests;
		private int errors;
		private int failures;
		private int skipped;
		
		private List<ProcessFileTestDetails> fileTestDetails = new ArrayList<ProcessFileTestDetails>();
		
		public ProcessTestDetails()
		{
			
		}
		
		
		
		public ProcessTestDetails(String processName, int totalTests,int errors, int failures, int skipped) 
		{
			this.processName = processName;
			this.totalTests = totalTests;
			this.errors = errors;
			this.failures = failures;
			this.skipped = skipped;
		}



		public String getProcessName() 
		{
			return processName;
		}
		public void setProcessName(String processName)
		{
			this.processName = processName;
		}
		public int getTotalTests() 
		{
			return totalTests;
		}
		public void incrementTotalTests()
		{
			this.totalTests++;
		}
		public int getErrors() 
		{
			return errors;
		}
		public void incrementErrors() 
		{
			this.errors++;
		}
		public int getFailures() 
		{
			return failures;
		}
		public void incrementFailures() 
		{
			this.failures++;
		}
		public int getSkipped() 
		{
			return skipped;
		}
		public void incrementSkipped() 
		{
			this.skipped++;
		}
		/**
		 * @param assertions number of assertions of a test case that were not executed
		 */
		public void addSkipped(int assertions)
		{
			this.skipped += assertions;
		}
		public String getSuccessRate() 
		{
			float success = 0;
			
			if( failures == 0 && errors == 0)
			{
				success = 1 * 100;
			}
			else if(errors == totalTests){
				success = 0;
			}
			else if( failures == totalTests )
			{
				success = 0;
			}
			else 
			{
				success = ((float)(totalTests - failures - errors) / (float)totalTests) * 100;
			}
			return String.valueOf( format.format(success) );
			}


		
		public List<ProcessFileTestDetails> getFileTestDetails()
		{
			return fileTestDetails;
		}


		public void setFileTestDetails(List<ProcessFileTestDetails> fileTestDetails)
		{
			this.fileTestDetails = fileTestDetails;
		}



		public String getSuiteName() {
			return suiteName;
		}



		public void setSuiteName(String suiteName) {
			this.suiteName = suiteName;
		}
		
	}
	
	
	public class ProcessFileTestDetails
	{
		
		private String fileName;
		private int totalAssertions;
		private int failures;
		private int errors;
		private int skipped;
		private List<String> assertionFailures = new ArrayList<>();
		private List<String> skippedAssertions = new ArrayList<>();
		private List<String> failureDataList = new ArrayList<>();
		
		public ProcessFileTestDetails()
		{
			
		}
		
		public ProcessFileTestDetails(String fileName, int totalAssertions) 
		{
			this.fileName = fileName;
			this.totalAssertions = totalAssertions;
		}

		public String getFileName() 
		{
			return fileName;
		}
		public void setFileName(String fileName) 
		{
			this.fileName = fileName;
		}
		public int getTotalAssertions() 
		{
			return totalAssertions;
		}
		public void setTotalAssertions(int totalAssertions) 
		{
			this.totalAssertions = totalAssertions;
		}

		public int getFailures() 
		{
			return failures;
		}
		
		public int getErrors() 
		{
			return errors;
		}
		
		public void incrementFailures()
		{
			this.failures++;
		}
		
		public void incrementErrors()
		{
			this.errors++;
		}

		public List<String> getAssertionFailures() 
		{
			return assertionFailures;
		}

		public void setAssertionFailures(List<String> assertionFailures) {
			this.assertionFailures = assertionFailures;
		}
		
		public void addAssertionFailure( String str)
		{
			assertionFailures.add(str);
		}

		public List<String> getFailureData() {
			return failureDataList;
		}

		public void addFailureData(String failureData) {
			failureDataList.add(failureData);
		}
		
		/**
		 * @return number of assertions of the test case that were not executed
		 */
		public int getSkipped() {
			return skipped;
		}

		/**
		 * @param skipped see {@link #getSkipped()}
		 */
		public void setSkipped(int skipped) {
			this.skipped = skipped;
		}

		/**
		 * @return names of the assertions that were not executed
		 */
		public List<String> getSkippedAssertions() {
			return skippedAssertions;
		}

		/**
		 * @param name report name of an assertion that was not executed
		 */
		public void addSkippedAssertion(String name) {
			skippedAssertions.add(name);
		}

	}
	

	public class Summary
	{
		
		public String getTotalTests()
		{
			int totaltests = 0;
			
			for( int count = 0 ; count < completeResult.getModuleResult().size() ; count++ )
			{
				TestSuiteResultDTO result = (TestSuiteResultDTO) completeResult.getModuleResult().get( count );
				for( int i = 0 ; i < result.getTestSetResult().size() ; i++ )
				{
					
					totaltests = totaltests + ((TestSetResultDTO)result.getTestSetResult().get(i)).getTestCaseResult().size();
				}

			}
			
			
			return String.valueOf(totaltests);
		}
		
		public String getErrors()
		{
			
			int totalErrors  = 0; 
			
			for( int count = 0 ; count < completeResult.getModuleResult().size() ; count++ )
			{
				TestSuiteResultDTO result = (TestSuiteResultDTO) completeResult.getModuleResult().get( count );
				for( int i =0 ; i < result.getTestSetResult().size() ; i++ )
				{
					TestSetResultDTO testset = (TestSetResultDTO) result.getTestSetResult().get( i );

					
					for( int j = 0 ; j < testset.getTestCaseResult().size() ; j++ )
					{
						TestCaseResultDTO testcase = (TestCaseResultDTO) testset.getTestCaseResult().get( j );
						if( testcase.getProcessFailures() > 0 )
						{
							totalErrors++;
						}
						
					}
				}

			}
			return String.valueOf(totalErrors);
		}
		
		public String getSkipped()
		{
			// AMBW-60033 : assertions that were not executed (always 0 before)
			int totalSkipped = 0;
			for( int count = 0 ; count < completeResult.getModuleResult().size() ; count++ )
			{
				TestSuiteResultDTO result = (TestSuiteResultDTO) completeResult.getModuleResult().get( count );
				for( int i = 0 ; i < result.getTestSetResult().size() ; i++ )
				{
					TestSetResultDTO testset = (TestSetResultDTO) result.getTestSetResult().get( i );
					for( int j = 0 ; j < testset.getTestCaseResult().size() ; j++ )
					{
						totalSkipped += AssertionCheckFormatter.skippedAssertions((TestCaseResultDTO) testset.getTestCaseResult().get( j ));
					}
				}
			}
			return String.valueOf(totalSkipped);
		}
		
		public String getFailures()
		{
			
			int totalfailure = 0;
			
			for( int count = 0 ; count < completeResult.getModuleResult().size() ; count++ )
			{
				TestSuiteResultDTO result = (TestSuiteResultDTO) completeResult.getModuleResult().get( count );
				for( int i =0 ; i < result.getTestSetResult().size() ; i++ )
				{
					TestSetResultDTO testset = (TestSetResultDTO) result.getTestSetResult().get( i );

					
					for( int j = 0 ; j < testset.getTestCaseResult().size() ; j++ )
					{
						TestCaseResultDTO testcase = (TestCaseResultDTO) testset.getTestCaseResult().get( j );
						if( testcase.getAssertionFailure() > 0 )
						{
							totalfailure++;
						}
					}
				}

			}
			return String.valueOf(totalfailure);
		}
		
		public String getPercentage()
		{
			float success = 0;

			if( Integer.valueOf(getFailures()) == 0 && Integer.valueOf(getErrors()) == 0 )
			{
				success = 100;
			}
			else if( Integer.valueOf(getFailures()) == Integer.valueOf(getTotalTests()) )
			{
				success = 0;
			}
			else if( Integer.valueOf(getErrors()) == Integer.valueOf(getTotalTests()) )
			{
				success = 0;
			}
			
			else 
			{
				success = (((float)(Integer.valueOf(getTotalTests()) - Integer.valueOf(getFailures()) - Integer.valueOf(getErrors()))/ ((float)Integer.valueOf(getTotalTests())) ))* 100;
			}
			return String.valueOf( format.format(success) );
		}
		
	}
	
	
	public class Packages
	{
		
	}
	
	
}
