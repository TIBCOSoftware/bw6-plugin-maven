package com.tibco.bw.maven.plugin.test.rest;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.io.FileUtils;
import org.apache.maven.project.MavenProject;

import com.tibco.bw.maven.plugin.test.dto.TestSuiteDTO;
import com.tibco.bw.maven.plugin.test.helpers.BWTestConfig;
import com.tibco.bw.maven.plugin.test.helpers.TestFileParser;
import com.tibco.bw.maven.plugin.testsuite.BWTestSuiteLoader;
import com.tibco.bw.maven.plugin.utils.BWFileUtils;

public class AssertionsLoader 
{

	MavenProject project;
	
	  File esmFile;

	private final List<TestFileError> testFileErrors = new ArrayList<>();
	
	public AssertionsLoader( MavenProject project)
	{
		
		this.project = project;
	}
	
	public AssertionsLoader(File file)
		{
			this.esmFile = file;
	 	}
	 
	
	@SuppressWarnings({ "unused", "rawtypes" })
	public TestSuiteDTO loadAssertions() throws Exception
	{
		List<File> files = getAssertionsFromProject();
		Map<String, List<File>> testSuiteMap = BWTestConfig.INSTANCE.getTestSuiteMap(this.project);
		TestSuiteDTO suite = new TestSuiteDTO();
		List testCaseList = new ArrayList();
		BWTestConfig.INSTANCE.getLogger().info("");
		//BWTestConfig.INSTANCE.getLogger().info("-----------------BW Engine Logs End--------------------");

		if(null != BWTestConfig.INSTANCE.getTestSuiteName() && !BWTestConfig.INSTANCE.getTestSuiteName().isEmpty()){
			for (String suiteName : BWTestConfig.INSTANCE.getTestSuiteNameList(this.project)){
				BWTestConfig.INSTANCE.getLogger().info("");
				BWTestConfig.INSTANCE.getLogger().info(" ## Running Test Suite "+ suiteName + " ##");
				for( File file : testSuiteMap.get(suiteName) ){
					
					BWTestConfig.INSTANCE.getLogger().info("      Running Test for "+ file.getName());

					collectAssertions(file, suite);
				}
			}
			return suite;
		}
		else{
			for( File file : files )
			{
				BWTestConfig.INSTANCE.getLogger().info("## Running Test for "+file.getName()+" ##");

				collectAssertions(file, suite);

			}

			return suite;
		}
	}
	
	public TestSuiteDTO loadAssertionsFromESM() throws Exception
	{
		TestSuiteDTO suite = new TestSuiteDTO();
		String filePath = esmFile.getAbsolutePath();
		Map<String, List<File>> testSuiteMap = BWTestConfig.INSTANCE.getEsmTestSuiteMap(filePath);
		
		if(null !=testSuiteMap && !testSuiteMap.isEmpty()){
			for (String suiteName : BWTestConfig.INSTANCE.getEsmTestSuiteNameList(filePath)){
				BWTestConfig.INSTANCE.getLogger().info("");
				BWTestConfig.INSTANCE.getLogger().info(" ## Running Test Suite ["+ suiteName+"]" +" From ESM ["+ esmFile.getName()  + "] ##");
				for( File file : testSuiteMap.get(suiteName) ){
					
					BWTestConfig.INSTANCE.getLogger().info("      Running Test for "+ file.getName());

					String assertionxml = FileUtils.readFileToString( file );

					TestFileParser.INSTANCE.collectAssertions(assertionxml , suite ,filePath);
				}
			}
			return suite;
		}else{
			List<File> files = getAssertionsFromESM();
			for( File file : files )
			{
				BWTestConfig.INSTANCE.getLogger().info("");

				
				BWTestConfig.INSTANCE.getLogger().info("## Running Test for "+file.getName()+" ##");

				String assertionxml = FileUtils.readFileToString( file );

				TestFileParser.INSTANCE.collectAssertions(assertionxml , suite ,filePath);

			}

			return suite;
		}
		
	}

	
	/**
	 * @return the test files of the module that could not be read by {@link #loadAssertions()}
	 */
	public List<TestFileError> getTestFileErrors()
	{
		return Collections.unmodifiableList(testFileErrors);
	}

	/**
	 * AMBW-60033 : a test file that cannot be read used to be skipped with an INFO line, so the build passed
	 * without running its tests. It is now kept as a test error, which the reports show and which fails the build.
	 */
	private void collectAssertions( File file , TestSuiteDTO suite ) throws IOException
	{
		String assertionxml = FileUtils.readFileToString( file );
		try {
			TestFileParser.INSTANCE.collectAssertions(assertionxml , suite ,project.getBasedir().getAbsolutePath());
		} catch (Exception e) {
			TestFileError error = new TestFileError(file, assertionxml, e);
			testFileErrors.add(error);
			BWTestConfig.INSTANCE.getLogger().error("## ERRORS in collecting assertions - Test file " + file.getName()
					+ " cannot be run : " + error.getMessage() + " ##", e);
		}
	}

	private List<File> getAssertionsFromProject()
	{
			return BWTestConfig.INSTANCE.getTestCasesList(this.project);
	
	}
	
	private List<File> getAssertionsFromESM()
	{
			return BWTestConfig.INSTANCE.getEsmTestCasesList(esmFile.getAbsolutePath());
	
	}
	
	/**
	 * AMBW-60033 : a test file that could not be read. It is reported as a test error of the process it tests.
	 */
	public static final class TestFileError
	{
		private static final Pattern LOCATION = Pattern.compile("\\blocation\\s*=\\s*\"([^\"]*)\"");

		private static final Pattern PROCESS = Pattern.compile("<ProcessNode\\b[^>]*?\\bId\\s*=\\s*\"([^\"]*)\"");

		private final File file;

		private final String location;

		private final String processName;

		private final String message;

		TestFileError( File file , String contents , Exception cause )
		{
			this.file = file;
			String declaredLocation = find(LOCATION, contents);
			this.location = declaredLocation != null ? declaredLocation : file.getPath();
			this.processName = find(PROCESS, contents);
			this.message = cause.getMessage() != null ? cause.getMessage() : "the test file could not be read (" + cause.getClass().getName() + ")";
		}

		/**
		 * @return the test file
		 */
		public File getFile()
		{
			return file;
		}

		/**
		 * @return the location the test file declares (the name its results carry), else its path
		 */
		public String getLocation()
		{
			return location;
		}

		/**
		 * @return the process the test file tests, or null when it cannot be found in the file
		 */
		public String getProcessName()
		{
			return processName;
		}

		/**
		 * @return why the test file could not be read
		 */
		public String getMessage()
		{
			return message;
		}

		private static String find( Pattern pattern , String contents )
		{
			Matcher matcher = contents == null ? null : pattern.matcher(contents);
			return matcher != null && matcher.find() ? matcher.group(1) : null;
		}
	}
	
}
