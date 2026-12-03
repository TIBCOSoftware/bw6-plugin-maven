package com.tibco.bw.maven.plugin.test.rest;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.jar.Manifest;
import java.util.logging.Logger;

import javax.ws.rs.client.Client;
import javax.ws.rs.client.ClientBuilder;
import javax.ws.rs.client.Entity;
import javax.ws.rs.client.WebTarget;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.UriBuilder;
import javax.xml.bind.JAXBContext;
import javax.xml.bind.JAXBException;
import javax.xml.bind.Marshaller;

import org.apache.commons.io.FileUtils;
import org.apache.maven.model.Dependency;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugin.logging.Log;
import org.apache.maven.project.MavenProject;
import org.glassfish.jersey.client.ClientConfig;
import org.glassfish.jersey.filter.LoggingFilter;
import org.glassfish.jersey.jackson.JacksonFeature;
import org.glassfish.jersey.media.multipart.MultiPartFeature;

import com.tibco.bw.maven.plugin.osgi.helpers.ManifestParser;
import com.tibco.bw.maven.plugin.osgi.helpers.Version;
import com.tibco.bw.maven.plugin.osgi.helpers.VersionParser;
import com.tibco.bw.maven.plugin.test.dto.AssertionResultDTO;
import com.tibco.bw.maven.plugin.test.dto.BWTestSuiteDTO;
import com.tibco.bw.maven.plugin.test.dto.CompleteReportDTO;
import com.tibco.bw.maven.plugin.test.dto.ModuleInfoDTO;
import com.tibco.bw.maven.plugin.test.dto.TestCaseDTO;
import com.tibco.bw.maven.plugin.test.dto.TestCaseResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSetDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSetResultDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSuiteDTO;
import com.tibco.bw.maven.plugin.test.dto.TestSuiteResultDTO;
import com.tibco.bw.maven.plugin.test.helpers.AssertionCheckFormatter;
import com.tibco.bw.maven.plugin.test.helpers.AssertionRowNames;
import com.tibco.bw.maven.plugin.test.helpers.AssertionValues;
import com.tibco.bw.maven.plugin.test.helpers.BWTestConfig;
import com.tibco.bw.maven.plugin.test.helpers.GoldOutputDiff;
import com.tibco.bw.maven.plugin.test.helpers.NotExecutedAssertions;
import com.tibco.bw.maven.plugin.test.helpers.TestFileParser;
import com.tibco.bw.maven.plugin.test.report.JUnitReportWriter;
import com.tibco.bw.maven.plugin.test.setuplocal.BWTestExecutor;
import com.tibco.bw.maven.plugin.utils.BWFileUtils;
import com.tibco.bw.maven.plugin.utils.BWProjectUtils;
import com.tibco.bw.maven.plugin.utils.BWProjectUtils.MODULE;

public class BWTestRunner 
{

	private static final String CONTEXT_ROOT = "/bwut";
	private static final String TEST_REPORT_FILE = "bwtestreport.xml";
	private static final String JUNIT_REPORT_FILE = "generatedJunitReport.xml";
	private Client jerseyClient;
	private WebTarget r;
	private String scheme = "http";
	private final String host;
	private final int port;
	File reportDir = new File( BWTestConfig.INSTANCE.getProject().getBasedir() , "target/bwtest");
	// AMBW-60033 : JUnit timestamp of the run when the runtime does not report the start time of its test cases
	private String runStartTimestamp;
	

	public BWTestRunner(final String host, final int port) {
		this.host = host;
		this.port = port;
	}
	
	
	private void init() 
	{
		if (this.jerseyClient == null) 
		{
			ClientConfig clientConfig = new ClientConfig();
			clientConfig.register(JacksonFeature.class).register(MultiPartFeature.class);
			
			if(BWTestConfig.INSTANCE.getLogger().isDebugEnabled()){
				Logger logger = Logger.getLogger(getClass().getName());
				clientConfig.register(new LoggingFilter(logger, true));
			}
			this.jerseyClient = ClientBuilder.newClient(clientConfig);
		}
		this.r = this.jerseyClient.target(UriBuilder.fromPath(CONTEXT_ROOT).scheme(this.scheme).host(this.host).port(this.port).build());
		reportDir.mkdirs();
	
	}
	
	public void runTests() throws MojoFailureException, Exception
	{
		init();
		deleteStaleReports();
		runStartTimestamp = JUnitReportWriter.currentTimestamp();
		removePidFolder();
		r.path("tests").path("enabledebug").request().get();
		
		List<MavenProject> projects = BWTestConfig.INSTANCE.getSession().getProjects();
		
		CompleteReportDTO result = new CompleteReportDTO();
		
		TestSuiteDTO suite = null;
		
		int failures = 0;
		
		if(BWTestConfig.INSTANCE.getRunESMTest()==true){
			for(File baseDirectory : BWTestConfig.INSTANCE.getESMDirectories()){
				failures = failures + runTestsPerESM( baseDirectory , result ,suite);	
			}
		}
		
		for( MavenProject project : projects )
		{
			if( project.getPackaging().equals("bwmodule") && !isCXF(project))	//skip tests if CXF
			{
				
				failures = failures + runTestsPerModule( project , result );	
				
			}
			
		}
		
		saveReport(result);
		
		if( failures > 0 )
		{
        	throw new MojoFailureException( "There are tests failure. Please refer to test results for individual test results" );
        }

		
	}
	
	/**
	 * AMBW-60033 : a run that stops before its reports are saved must not leave the reports of the previous run
	 * behind, as the Studio JUnit view and CI servers would show them as the result of this run.
	 */
	private void deleteStaleReports() {
		for (String name : new String[] { TEST_REPORT_FILE, JUNIT_REPORT_FILE }) {
			File report = new File(reportDir, name);
			if (report.exists() && !report.delete()) {
				BWTestConfig.INSTANCE.getLogger().warn("Could not delete the test report of the previous run : " + report.getPath());
			}
		}
	}
	
	private void removePidFolder() throws IOException {
		String parentFolder = getWorkspacepath() + ".parent";
		File file = new File(parentFolder);
		if (file.exists()) {
			File[] files = file.listFiles();
			if (files != null) {
				for (File tempFile : files) {
					if (tempFile!= null && tempFile.getName().startsWith("pid_")) {
						FileUtils.deleteDirectory(tempFile);
					}
				}
			}
		}
	}
	
	private String getWorkspacepath() {
		String workspacePath= System.getProperty("user.dir");
		String wsPath= workspacePath;
		if(wsPath.indexOf(".parent")!=-1){
			wsPath= workspacePath.substring(0, workspacePath.lastIndexOf(".parent"));
		}
		return wsPath;
	}
	
	private boolean isCXF(MavenProject project){
		for(Dependency dep : project.getDependencies()){
			if(dep.getArtifactId().equalsIgnoreCase("com.tibco.xml.cxf.common")){
				return true;
			}
		}
		return false;
	}
	
	@SuppressWarnings("unchecked")
	public int runTestsPerModule( MavenProject project , CompleteReportDTO result ) throws MojoFailureException, Exception
	{
			AssertionsLoader loader = new AssertionsLoader( project);
			TestSuiteDTO suite = loader.loadAssertions();

			BWTestConfig.INSTANCE.getLogger().info( "Starting Tests in Module : " + project.getArtifactId() );			
			
			ModuleInfoDTO minfo = getModuleInfo( project );
			
			suite.setModuleInfo(minfo);
			prepareRequest(suite);

	        printTestStats(suite);

	        /*String response = r.path("tests").path("runtest").request(MediaType.APPLICATION_XML).post(Entity.entity(suite, MediaType.APPLICATION_XML) , String.class);
	        BWTestConfig.INSTANCE.getLogger().info(response);*/
	        
			TestSuiteResultDTO resultDTO = r.path("tests").path("runtest").request(MediaType.APPLICATION_XML).post(Entity.entity(suite, MediaType.APPLICATION_XML) , TestSuiteResultDTO.class);
			if( null != resultDTO ){
				completeResult(suite, resultDTO);
				addTestFileErrors(resultDTO, loader.getTestFileErrors());
				int failures = printTestResults(resultDTO, suite, project);
				result.getModuleResult().add(resultDTO);
				
				return failures;
			}
			else{
				throw new MojoFailureException("An Exception occurred while running test. Please enable BW debug logs to know more.");
			}
		

			
		
	}
	
	
	@SuppressWarnings("unchecked")
	public int runTestsPerESM( File project , CompleteReportDTO result, TestSuiteDTO suite ) throws MojoFailureException, Exception
	{
			AssertionsLoader loader = new AssertionsLoader(project);
			 suite = loader.loadAssertionsFromESM();

			//BWTestConfig.INSTANCE.getLogger().info( "Starting Tests in Module : " + project.getArtifactId() );			
			
			ModuleInfoDTO minfo = getModuleInfoFromESM( project );
			
			suite.setModuleInfo(minfo);
			prepareRequest(suite);
			
			printTestStats(suite);
			
			TestSuiteResultDTO resultDTO = r.path("tests").path("runtest").request(MediaType.APPLICATION_XML).post(Entity.entity(suite, MediaType.APPLICATION_XML) , TestSuiteResultDTO.class);
			if( null != resultDTO ){
				completeResult(suite, resultDTO);
				int failures = printTestResults(resultDTO, suite, null);
				result.getModuleResult().add(resultDTO);
				
				return failures;
			}
			else{
				throw new MojoFailureException("An Exception occurred while running test. Please enable BW debug logs to know more.");
			}
			
		
	}
	
	/**
	 * AMBW-60033 : tells the runtime that this plugin reads one row per check with its values and a skipped row
	 * per assertion that was not executed (report contract 2), and passes the reportChecks parameter.
	 */
	private static void prepareRequest( TestSuiteDTO suite )
	{
		suite.setReportContract(TestSuiteDTO.REPORT_CONTRACT);
		suite.setReportChecks(BWTestConfig.INSTANCE.getReportChecks());
		BWTestConfig.INSTANCE.getLogger().debug("Requesting test results with report contract " + suite.getReportContract()
				+ ", reportChecks " + (suite.getReportChecks() == null ? "(runtime default)" : suite.getReportChecks()));
	}

	/**
	 * AMBW-60033 : logs every result row received from the runtime (debug) and, when the runtime only counts the
	 * declared assertions it did not execute (older runtimes), adds a skipped row for each of them so that the
	 * reports can name them.
	 */
	private static void completeResult( TestSuiteDTO suite , TestSuiteResultDTO resultDTO )
	{
		Log log = BWTestConfig.INSTANCE.getLogger();
		for( int i = 0 ; i < resultDTO.getTestSetResult().size() ; i++ )
		{
			TestSetResultDTO testset = (TestSetResultDTO) resultDTO.getTestSetResult().get( i );
			for( int j = 0 ; j < testset.getTestCaseResult().size() ; j++ )
			{
				TestCaseResultDTO testcase = (TestCaseResultDTO) testset.getTestCaseResult().get( j );
				if( log.isDebugEnabled() )
				{
					logResultRows( log , testset , testcase );
				}
				int added = NotExecutedAssertions.addMissingRows( findDeclaredTestCase( suite , i , j , testset , testcase ) , testcase );
				if( added > 0 )
				{
					log.debug( "Test case " + testcase.getTestCaseFile() + " : " + added
							+ " assertion(s) without a result reported as not executed (the BW runtime only counted them)" );
				}
			}
		}
	}

	private static void logResultRows( Log log , TestSetResultDTO testset , TestCaseResultDTO testcase )
	{
		log.debug( "Result of test case " + testcase.getTestCaseFile() + " for process " + testset.getProcessName()
				+ " : assertions=" + testcase.getAssertions() + ", assertionsRun=" + testcase.getAssertionsRun()
				+ ", assertionFailure=" + testcase.getAssertionFailure() + ", processFailures=" + testcase.getProcessFailures()
				+ ", activityAssertions=" + testcase.getActivityAssertions() + ", durationMs=" + testcase.getDurationMs()
				+ ", startTime=" + testcase.getStartTime() );
		int index = 0;
		for( Object item : testcase.getAssertionResult() )
		{
			if( !(item instanceof AssertionResultDTO) )
			{
				continue;
			}
			AssertionResultDTO row = (AssertionResultDTO) item;
			log.debug( "  row " + (++index) + " : activity=" + row.getActivityName()
					+ ", assertion=" + row.getAssertionIndex() + (row.getAssertionLabel() != null ? " [" + row.getAssertionLabel() + "]" : "")
					+ ", check=" + row.getAssertionCheckIndex() + (row.getCheckName() != null ? " [" + row.getCheckName() + "]" : "")
					+ ", checkIndex=" + row.getCheckIndex() + ", status=" + row.getAssertionStatus()
					+ ", expected=" + row.getExpected() + ", actual=" + row.getActual()
					+ ", errorType=" + row.getErrorType() + ", mode=" + row.getAssertionMode() + ", direction=" + row.getDirection()
					+ ", execution=" + row.getExecutionIndex() + ", iteration=" + row.getIteration()
					+ ", location=" + row.getLocation() + ", instance=" + row.getInstanceId() + ", message=" + row.getMessage() );
		}
	}

	/** The runtime answers the test sets and test cases in the order they were sent. */
	private static TestCaseDTO findDeclaredTestCase( TestSuiteDTO suite , int setIndex , int caseIndex , TestSetResultDTO testset , TestCaseResultDTO testcase )
	{
		if( setIndex >= suite.getTestSetList().size() )
		{
			return null;
		}
		TestSetDTO set = (TestSetDTO) suite.getTestSetList().get( setIndex );
		if( !Objects.equals( set.getProcessName() , testset.getProcessName() ) || caseIndex >= set.getTestCaseList().size() )
		{
			return null;
		}
		TestCaseDTO declared = (TestCaseDTO) set.getTestCaseList().get( caseIndex );
		return Objects.equals( declared.getTestCaseFile() , testcase.getTestCaseFile() ) ? declared : null;
	}

	/**
	 * AMBW-60033 : a test file that could not be read becomes a failed test case of its process, with an error row,
	 * so that the reports show it and the build fails.
	 */
	@SuppressWarnings("unchecked")
	private static void addTestFileErrors( TestSuiteResultDTO resultDTO , List<AssertionsLoader.TestFileError> errors )
	{
		for( AssertionsLoader.TestFileError error : errors )
		{
			String processName = error.getProcessName() != null ? error.getProcessName()
					: BWFileUtils.getFileNameWithoutExtn( error.getFile().getName() );
			TestSetResultDTO testset = null;
			for( Object item : resultDTO.getTestSetResult() )
			{
				if( item instanceof TestSetResultDTO && processName.equals( ((TestSetResultDTO) item).getProcessName() ) )
				{
					testset = (TestSetResultDTO) item;
					break;
				}
			}
			if( testset == null )
			{
				testset = new TestSetResultDTO();
				testset.setProcessName( processName );
				testset.setPackageName( BWFileUtils.getFileNameWithoutExtn( processName ) );
				resultDTO.getTestSetResult().add( testset );
			}
			AssertionResultDTO row = new AssertionResultDTO();
			row.setActivityName( AssertionRowNames.RUNNER_ERROR_ACTIVITY );
			row.setInstanceId( AssertionRowNames.RUNNER_ERROR_ACTIVITY );
			row.setAssertionStatus( AssertionCheckFormatter.STATUS_FAILED );
			row.setErrorType( AssertionCheckFormatter.INVALID_TEST_FILE );
			row.setMessage( "Test file " + error.getFile().getName() + " could not be read : " + error.getMessage() );
			TestCaseResultDTO testcase = new TestCaseResultDTO();
			testcase.setTestCaseFile( error.getLocation() );
			testcase.setProcessFailures( 1 );
			testcase.getAssertionResult().add( row );
			testset.getTestCaseResult().add( testcase );
		}
	}
	
	private ModuleInfoDTO getModuleInfo( MavenProject module )
	{
		
		
		Manifest mf = ManifestParser.parseManifest( module.getBasedir() );
		MODULE mfModule =  BWProjectUtils.getModuleType(mf);
		MavenProject application = null;
		if(mfModule == MODULE.SHAREDMODULE && !module.hasParent()) {
			application = BWProjectUtils.getSharedModule(BWTestConfig.INSTANCE.getSession()); 
		}else {
			application = BWProjectUtils.getApplicationProject(BWTestConfig.INSTANCE.getSession()); 
		} 
		
		Manifest projectManifest = ManifestParser.parseManifest( module.getBasedir() );
		String moduleVersion = projectManifest.getMainAttributes().getValue("Bundle-Version");
		String moduleName = projectManifest.getMainAttributes().getValue("Bundle-SymbolicName");

		
		Manifest appManifest = ManifestParser.parseManifest( application.getBasedir() );
		Version version = VersionParser.parseVersion(appManifest.getMainAttributes().getValue("Bundle-Version"));
		String appVersion = version.getMajor() + "." + version.getMinor();
		
		String appName = appManifest.getMainAttributes().getValue("Bundle-SymbolicName");
		
		
		ModuleInfoDTO minfo = new ModuleInfoDTO();
		minfo.setAppName(appName);
		minfo.setAppVersion(appVersion);
		minfo.setModuleName(moduleName);
		minfo.setModuleVersion(moduleVersion);

		return minfo;
	}
	
	private ModuleInfoDTO getModuleInfoFromESM( File module )
	{
		
		
		MavenProject application = BWProjectUtils.getApplicationProject(BWTestConfig.INSTANCE.getSession()); 
		
		Manifest projectManifest = ManifestParser.parseManifest( module );
		String moduleVersion = projectManifest.getMainAttributes().getValue("Bundle-Version");
		String moduleName = projectManifest.getMainAttributes().getValue("Bundle-SymbolicName");

		
		Manifest appManifest = ManifestParser.parseManifest( application.getBasedir() );
		Version version = VersionParser.parseVersion(appManifest.getMainAttributes().getValue("Bundle-Version"));
		String appVersion = version.getMajor() + "." + version.getMinor();
		
		String appName = appManifest.getMainAttributes().getValue("Bundle-SymbolicName");
		
		
		ModuleInfoDTO minfo = new ModuleInfoDTO();
		minfo.setAppName(appName);
		minfo.setAppVersion(appVersion);
		minfo.setModuleName(moduleName);
		minfo.setModuleVersion(moduleVersion);

		return minfo;
	}
	
	private void saveReport( CompleteReportDTO resultDTO) 
	{
		try {

			
			reportDir.mkdirs();
			File resultFile = new File( reportDir , TEST_REPORT_FILE);
			
			JAXBContext jaxbContext = JAXBContext.newInstance(CompleteReportDTO.class);
			Marshaller jaxbMarshaller = jaxbContext.createMarshaller();

			// output pretty printed
			jaxbMarshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, true);

			jaxbMarshaller.marshal(resultDTO, resultFile);
			//jaxbMarshaller.marshal(resultDTO, System.out);
			
			File generatedResultFile = new File( reportDir , JUNIT_REPORT_FILE);
			JUnitReportWriter writer = new JUnitReportWriter();
			writer.setHostname(host);
			writer.setDefaultTimestamp(runStartTimestamp);
			GeneratejunitReport obj = new GeneratejunitReport();
			obj.genereateReport(resultFile.getPath(), generatedResultFile.getPath(), writer);

		      } catch (JAXBException e) {
			e.printStackTrace();
		      }
	}

	private void printTestStats( TestSuiteDTO suite )
	{
		StringBuilder builder = new StringBuilder();
		
		builder.append( "Uploading tests for Processes in Module :  " + suite.getModuleInfo().getModuleName() );
		
		for( int i = 0 ; i < suite.getTestSetList().size() ; i++ )
		{
			builder.append( "\n " + ((TestSetDTO)suite.getTestSetList().get( i)).getProcessName() );
		}
		
		
        BWTestConfig.INSTANCE.getLogger().info( builder.toString() );
		
	}
	
	private int printTestResults( TestSuiteResultDTO result, TestSuiteDTO suite, MavenProject project ) throws MojoFailureException
	{
		StringBuilder builder = new StringBuilder();
		int totaltests = 0;
		int totalsuccess = 0;
		int totalfailure = 0;
		int totalSkipped = 0;
//		int totalProcessFailure = 0;
		int totalNoOfAssertions = 0;
		int totalSuccessAssertions =0;
		int totalAssertionFailure=0;
		// AMBW-55154 : -1 once a test case does not report its activity assertions (older runtime)
		int totalActivityAssertions = 0;
		int finalResult = 0;
		TestCaseResultDTO testcase = null;
		
		if (null != BWTestConfig.INSTANCE.getTestSuiteName() && !BWTestConfig.INSTANCE.getTestSuiteName().isEmpty() && null != project &&  !BWTestConfig.INSTANCE.getTestSuiteMap(project).isEmpty()) {
			Map<String, List<File>> testSuiteMap = BWTestConfig.INSTANCE.getTestSuiteMap(project);
			finalResult = printTestSuiteWiseResult(result, testSuiteMap);
			return finalResult;
		}
		
		if(result.getTestSetResult().isEmpty()) {
			return 0;
		}
		for( int i =0 ; i < result.getTestSetResult().size() ; i++ )
		{
			StringBuilder processFileBuilder = new StringBuilder();
			TestSetResultDTO testset = (TestSetResultDTO) result.getTestSetResult().get( i );
			builder.append("\n");
			processFileBuilder.append( "\nTests for " + testset.getProcessName() + "\n");
//			processFileBuilder.append( "Tests run : " + testset.getTestCaseResult().size() );

//			int success = 0;
			int failure = 0;
			int skipped = 0;
//			int processFilure = 0;
			
			for( int j = 0 ; j < testset.getTestCaseResult().size() ; j++ )
			{
				 boolean isFailed = false;
				 testcase = (TestCaseResultDTO) testset.getTestCaseResult().get( j );
				
				if( testcase.getAssertionFailure() > 0 )
				{
					failure= failure + testcase.getAssertionFailure();
					isFailed = true;
					if(suite.isShowFailureDetails()){
						printFailureDetails(testcase,testcase.getTestCaseFile(),testset.getProcessName(),"");
					}
				}
				if( testcase.getProcessFailures() > 0 )
				{
//					processFilure++;
//					totalProcessFailure++;
					isFailed = true;
				}
				// AMBW-60033 : a test case with failed assertions and a process failure is one failed test case
				if( isFailed )
				{
					totalfailure++;
				}
				if( testcase.getAssertionsRun()>0)
				{
					totalSuccessAssertions = totalSuccessAssertions + testcase.getAssertionsRun();
					
				}
				
				if(testcase.getAssertionFailure() >0) {
					totalAssertionFailure = totalAssertionFailure+testcase.getAssertionFailure();
				}
				totalNoOfAssertions = totalNoOfAssertions+testcase.getAssertions();
				totalActivityAssertions = AssertionCheckFormatter.sumActivityAssertions(totalActivityAssertions, testcase.getActivityAssertions());
				totaltests++;

				// AMBW-46991 BEGINS
				// AMBW-60033 : the skipped rows, else the count; never negative when a loop reported more rows than assertions
				int currSkipped = AssertionCheckFormatter.skippedAssertions(testcase);
				skipped = skipped + currSkipped;
				// AMBW-46991 ENDS
				
				processFileBuilder.append("\n" +"Test case run: "+testcase.getTestCaseFile()+"\t");
				processFileBuilder.append("\nTest Case: "+(isFailed ? "Failed":"Passed"));
				processFileBuilder.append("\nTotal Assertion: "+testcase.getAssertions()+AssertionCheckFormatter.assertionCountSuffix(testcase.getAssertions(), testcase.getActivityAssertions()));
				processFileBuilder.append("\tAssertion Success: "+testcase.getAssertionsRun());
				processFileBuilder.append("\tAssertion Failure: "+testcase.getAssertionFailure());
				processFileBuilder.append("\tTest Errors: "+testcase.getProcessFailures());
				processFileBuilder.append("\tAssertion Skipped: "+currSkipped);
				appendRowSummaries(processFileBuilder, testcase);
				if(!isFailed) {
					totalsuccess++;
				}
			}
//			totalsuccess = totalsuccess + success;
			//totalfailure = totalfailure + failure;
			totalSkipped = totalSkipped + skipped;
			builder.append( processFileBuilder.toString() );
			writeProcessResult( result.getModuleInfo().getModuleName() , testset , processFileBuilder.toString() );
		}
		
		builder.append( "\n\nTest Case Summary : \n");
		builder.append("Total: "+totaltests +"\tPassed: "+totalsuccess+"\tFailed: "+totalfailure);
//		builder.append( "Success : " + totalsuccess + "    Failure : " + totalfailure  + "    Skipped : " + totalSkipped + "    Errors : " + totalProcessFailure);
       
		builder.append( "\n\nTest Assertion Summary: \n");
		builder.append("Total: "+totalNoOfAssertions+AssertionCheckFormatter.assertionCountSuffix(totalNoOfAssertions, totalActivityAssertions) +"\tSuccess: "+totalSuccessAssertions+"\tFailure: "+totalAssertionFailure+ "\tSkipped: " + totalSkipped);
		
		BWTestConfig.INSTANCE.getLogger().info( builder.toString() );
//		
//		if(BWTestExecutor.INSTANCE.isSkippedTestError()) {
//			totalfailure = totalfailure + totalSkipped;
//		}
//		
		if(totalfailure>0){
        	finalResult = totalfailure;
        }
        
     
        return finalResult ;
        
	}
	
	private int printTestSuiteWiseResult(TestSuiteResultDTO result,Map<String, List<File>> testSuiteMap) {
		TestCaseResultDTO testcase = null;
		List<BWTestSuiteDTO> testSuiteList = new ArrayList<BWTestSuiteDTO>();
		BWTestSuiteDTO bwTestSuite = null;
		StringBuilder builder = new StringBuilder();
		int totalfailure = 0;
		int totalProcessFailure = 0;
		int totalsuccess = 0;
		int totalNoOfAssertions = 0;
		int totalSuccessAssertions =0;
		int totalAssertionFailure=0;
		// AMBW-55154 : -1 once a test case does not report its activity assertions (older runtime)
		int totalActivityAssertions = 0;
		int finalResult = 0;
		int totalSkipped = 0;
		int totaltests = 0;

		for (Map.Entry<String, List<File>> entry : testSuiteMap.entrySet()) {
			List<TestCaseResultDTO> testCaseList = new ArrayList<TestCaseResultDTO>();
			bwTestSuite = new BWTestSuiteDTO();
			bwTestSuite.setTestSuiteName(entry.getKey());
			for (File file : entry.getValue()) {
				for (int i = 0; i < result.getTestSetResult().size(); i++) {
					TestSetResultDTO testset = (TestSetResultDTO) result
							.getTestSetResult().get(i);

					for (int j = 0; j < testset.getTestCaseResult().size(); j++) {
						testcase = (TestCaseResultDTO) testset
								.getTestCaseResult().get(j);
						// BWCE-11850 : a parameterized .bwt contributes one result per input
						// row, so match on the file and collect every row - not just the first.
						String resultFile = TestFileParser.stripRowLabel(testcase.getTestCaseFile());
						if (file.getName().equals(
								resultFile.substring(
										resultFile.lastIndexOf("/") + 1))) {
							testCaseList.add(testcase);
						}
					}
				}
			}

			bwTestSuite.setTestCaseList(testCaseList);
			bwTestSuite.setTestCaseWithProcessNameMap(BWTestConfig.INSTANCE.getTestCaseWithProcessNameMap());
			testSuiteList.add(bwTestSuite);
		}
        result.setBWTestSuite(testSuiteList);
		for (BWTestSuiteDTO bwTestSuiteData : testSuiteList) {
			StringBuilder processFileBuilder = new StringBuilder();
			builder.append("\n");
			processFileBuilder.append("Tests for TestSuite "
					+ bwTestSuiteData.getTestSuiteName() + "\n");

			@SuppressWarnings("unchecked")
			List<TestCaseResultDTO> testCaseList = bwTestSuiteData
					.getTestCaseList();
			int success = 0;
			int failure = 0;
			int processFilure = 0;
			int skipped = 0;
			
			for (TestCaseResultDTO testCase : testCaseList) {
				 boolean isFailed = false;
				
				if (testCase.getAssertionFailure() > 0) {
					failure= failure+testCase.getAssertionFailure();
					isFailed = true;
					if (TestFileParser.INSTANCE.getshowFailureDetails()) {
						printFailureDetails(testCase,
								testCase.getTestCaseFile(),
								BWTestConfig.INSTANCE.getTestCaseWithProcessNameMap().get(TestFileParser.stripRowLabel(testCase.getTestCaseFile())),bwTestSuiteData.getTestSuiteName());
					}
				} 
				
				if (testCase.getProcessFailures() > 0) {
					//processFilure++;
					//totalProcessFailure++;
					isFailed = true;

				}
				// AMBW-60033 : a test case with failed assertions and a process failure is one failed test case
				if (isFailed) {
					totalfailure++;
				} 
				if (testCase.getAssertionsRun() > 0) {
					//success = success + testCase.getAssertionsRun();
					totalSuccessAssertions = totalSuccessAssertions + testCase.getAssertionsRun();
					
				}
				
				
				if ( testCase.getAssertionFailure() > 0) {
					totalAssertionFailure = totalAssertionFailure+ testCase.getAssertionFailure();
				}
				
				totalNoOfAssertions = totalNoOfAssertions+testCase.getAssertions();
				totalActivityAssertions = AssertionCheckFormatter.sumActivityAssertions(totalActivityAssertions, testCase.getActivityAssertions());
				totaltests++;
				
				int currSkipped = AssertionCheckFormatter.skippedAssertions(testCase);
				skipped = skipped + currSkipped;
				
				processFileBuilder.append("\n" +"Test case run: "+testCase.getTestCaseFile()+"\t");
				processFileBuilder.append("\nTest Case: "+(isFailed ? "Failed":"Passed"));
				processFileBuilder.append("\nTotal Assertion: "+testCase.getAssertions()+AssertionCheckFormatter.assertionCountSuffix(testCase.getAssertions(), testCase.getActivityAssertions()));
				processFileBuilder.append("\tAssertion Success: "+testCase.getAssertionsRun()+"\t");
				processFileBuilder.append("Assertion Failure: "+testCase.getAssertionFailure()+"\t");
				processFileBuilder.append("Test Errors: "+testCase.getProcessFailures()+"\t");
				processFileBuilder.append("Assertion Skipped: "+currSkipped+"\t");
				appendRowSummaries(processFileBuilder, testCase);
				processFileBuilder.append("\n");
				
				if(!isFailed) {
					totalsuccess++;
				}
				
			}
//			totalsuccess = totalsuccess+success;
//			totalSkipped = totalSkipped + skipped;
//			totalfailure = totalfailure + failure;		
			totalSkipped = totalSkipped + skipped;
			builder.append( processFileBuilder.toString() );
			//builder.append(processFileBuilder.toString());
		}
		
		
		builder.append( "\n\nTest Case Summary : \n");
		builder.append("Total: "+totaltests +"\tPassed: "+totalsuccess+"\tFailed: "+totalfailure);

		builder.append( "\n\nTest Assertion Summary: \n");
		builder.append("Total: "+totalNoOfAssertions+AssertionCheckFormatter.assertionCountSuffix(totalNoOfAssertions, totalActivityAssertions) +"\tSuccess: "+totalSuccessAssertions+"\tFailure: "+totalAssertionFailure+ "\tSkipped: " + totalSkipped);
		
		builder.append("\n");
		BWTestConfig.INSTANCE.getLogger().info(builder.toString());
		if (totalfailure > 0) {
			finalResult = totalfailure;
		} else {
			finalResult = totalProcessFailure;
		}

		return finalResult;

	}

	
	/**
	 * Logs the Fault Data of every failed row of a test case. AMBW-60033 : shows the expected and actual values of a
	 * failed check (never an XPath expression), and no longer rewrites the row, whose activity output used to be
	 * replaced by an element name in bwtestreport.xml and in the HTML report.
	 */
	private void printFailureDetails(TestCaseResultDTO testcase,String testCaseFile, String subProcessName, String testSuiteName) {
		for (AssertionResultDTO assertion : AssertionRowNames.of(testcase).rows()) {
			if (!AssertionCheckFormatter.isFailed(assertion)) {
				continue;
			}
			StringBuilder assertionFileBuilder = new StringBuilder();
			assertionFileBuilder.append("-----------------------------------------------------Fault Data---------------------------------------------------------------------\n");
			assertionFileBuilder.append(" Assertion Failed For Activity with name "+AssertionCheckFormatter.activityLabel(assertion));
			assertionFileBuilder.append(" in Process/Sub-Process ["+subProcessName+"]");
			if(null != testSuiteName && !testSuiteName.isEmpty()){
				assertionFileBuilder.append(" in TestSuite ["
						+ testSuiteName + "]");
			}
			assertionFileBuilder.append(" for TestCase File ["+testCaseFile+"]");
			assertionFileBuilder.append(" [Reason] - "+AssertionCheckFormatter.failureReason(assertion));
			assertionFileBuilder.append("\n");

			if (AssertionCheckFormatter.isError(assertion)) {
				// the reason already tells why the assertion could not be evaluated
			}
			else if (AssertionCheckFormatter.comparesValues(assertion)) {
				assertionFileBuilder.append(" [Expected:  "+AssertionValues.expected(assertion)+"]");
				assertionFileBuilder.append(" [Actual:  "+AssertionValues.actual(assertion)+"]");
				assertionFileBuilder.append("\n");
			}
			else {
				String cause = GoldOutputDiff.describe(assertion.getActivityOutput(), assertion.getGoldInput());
				if (cause != null) {
					assertionFileBuilder.append(" Potential Cause -->  ");
					assertionFileBuilder.append(cause);
				}
				else {
					assertionFileBuilder.append(" [Activity Output:  "+assertion.getActivityOutput()+"]");
					assertionFileBuilder.append(" [Gold Output:  "+assertion.getGoldInput()+"]");
				}
				assertionFileBuilder.append("\n");
			}

			BWTestConfig.INSTANCE.getLogger().error(assertionFileBuilder.toString());
		}
	}
		
	/**
	 * AMBW-60033 : one line per row that did not pass, named as in the JUnit report, with the expected and actual
	 * values of a failed check.
	 */
	private static void appendRowSummaries( StringBuilder builder , TestCaseResultDTO testcase )
	{
		AssertionRowNames names = AssertionRowNames.of(testcase);
		for (AssertionResultDTO row : names.rows()) {
			if (!AssertionCheckFormatter.isPassed(row)) {
				builder.append("\n\t").append(AssertionCheckFormatter.rowSummary(names.nameOf(row), row));
			}
		}
	}


	static File getReportFile(File reportsDirectory , String moduleName , String processName) {
		String fileName =  moduleName + "-" + processName + "." + "txt";
		return new File(reportsDirectory, fileName);
	}
	
	
	 private void writeProcessResult( String moduleName , TestSetResultDTO testset , String report )
	    {
	        File reportFile = getReportFile( reportDir , moduleName ,   testset.getProcessName()  );

	        PrintWriter writer = null;
	        try
	        {
	            Writer encodedStream = new OutputStreamWriter( new FileOutputStream( reportFile ), "UTF-8" );

	            writer = new PrintWriter( new BufferedWriter( encodedStream, 16 * 1024 ) );

	            writer.print( report );

	            writer.flush();
	        
	        }
	        catch ( Exception e )
	        {
	            e.printStackTrace();
	        }
	        finally 
	        {
	        	if ( writer != null )
	            {
	                writer.close();
	            }
	        }
	    }
	
	
}
