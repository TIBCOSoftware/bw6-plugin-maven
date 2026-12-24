package com.tibco.bw.maven.plugin.test.setuplocal;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.ws.rs.ProcessingException;

import com.tibco.bw.maven.plugin.test.helpers.BWTestConfig;

public class EngineLaunchConfigurator 
{

	public void loadConfiguration() throws Exception
	{
		
		List<String> customPropertyList = null;
		BufferedReader reader = readEnvFile();
		List<String> result = null; 
		
		String customEnginePropertyFile = BWTestExecutor.INSTANCE.getCustomArgEngine();
		
		if(null != customEnginePropertyFile && !customEnginePropertyFile.isEmpty()){
			BufferedReader proertyReader = null;
			try {
				
				URL url = new File(customEnginePropertyFile).toURI().toURL();
				proertyReader = new BufferedReader(
					        new InputStreamReader(url.openStream()));
			}
			catch (MalformedURLException ex){
				File file = new File(customEnginePropertyFile);
				if(!file.isAbsolute()){
					customEnginePropertyFile =	BWTestConfig.INSTANCE.getProject().getBasedir().getAbsolutePath().concat(file.getPath());
				}
				if (new File(customEnginePropertyFile).exists()) {
					proertyReader = new BufferedReader(new FileReader(customEnginePropertyFile));
				}
				else {
					throw new Exception("File Not Found " +customEnginePropertyFile);
				}

			}catch(ProcessingException e){
				throw e;
			}
			catch(Exception e){
				throw e;
			}
			
			customPropertyList =  readArguments( proertyReader, null);
		}
		
		if( reader == null )
		{
			throw new Exception();
		}
		
		List<String> list =  readArguments( reader, customPropertyList );

		int bwDebuggerPort = BWTestExecutor.INSTANCE.getBwDebuggerPort();
		if( bwDebuggerPort > 0 && isPropertySet( customPropertyList, BW_DEBUGGER_PORT_PROPERTY ) )
		{
			BWTestConfig.INSTANCE.getLogger().warn( "bwDebuggerPort " + bwDebuggerPort + " is not used: the customArgEngine file already sets " + BW_DEBUGGER_PORT_PROPERTY );
		}
		insertBeforeClasspath( list, bwDebuggerArguments( bwDebuggerPort, customPropertyList ) );

		result = list;

		
		BWTestConfig.INSTANCE.setLaunchConfig(result);	
		
		
	}
	
	private BufferedReader readEnvFile()
	{
		
		
		
		ClassLoader classLoader = getClass().getClassLoader();
	
		InputStream stream = null;
		
		if( isWindowsOS() )
		{
			
			stream = classLoader.getResourceAsStream(  "com/tibco/resources/win_environment.properties" );
		}
		else if(isMacOS()){
			stream = classLoader.getResourceAsStream(  "com/tibco/resources/mac_environment.properties" );
		}
		else
		{
			stream = classLoader.getResourceAsStream(  "com/tibco/resources/unix_environment.properties" );	
		}
		
		
		BufferedReader reader = new BufferedReader(new InputStreamReader(stream));
		return reader;
	}
	
	private boolean isWindowsOS()
	{
		
		String os = System.getProperty("os.name").toLowerCase();
		return (os.startsWith("windows"));
	}
	
	private boolean isMacOS()
	{
		String os = System.getProperty("os.name").toLowerCase();
		return (os.startsWith("mac"));
	}
	
	private List<String> readArguments( BufferedReader reader, List<String> customPropertyList )
	{
		String currentLine;
		
		String currentUsersHomeDir = System.getProperty("user.home");
		File file = new File(currentUsersHomeDir + "/bwutdev.properties"); 
		boolean isDev = file.exists();
		
		File custom_Java = new File(currentUsersHomeDir + "/customJavaPath.properties"); 
		boolean isCustomjava = custom_Java.exists();
		
		List<String> list = new ArrayList<String>();		
		try
		{
			
			while ( (currentLine = reader.readLine()) != null )
			{
				if( currentLine.startsWith("#"))
				{
					continue;
				}

				if( currentLine.contains("%%TIBCO_HOME%%"))
				{
					if(isCustomjava && currentLine.contains("tibcojre")) {
						Properties prop = new Properties();
						prop.load(new FileInputStream(custom_Java));
						Object customJavaPath = prop.get("customJavaPath");
						currentLine = customJavaPath.toString();

					} else {
						currentLine = currentLine.replace("%%TIBCO_HOME%%", BWTestConfig.INSTANCE.getTibcoHome() );
					}
				}
				if( currentLine.contains("%%BW_HOME%%"))
				{
					currentLine = currentLine.replace("%%BW_HOME%%", BWTestConfig.INSTANCE.getBwHome() );
					if(!BWTestExecutor.INSTANCE.getMockActivityList().isEmpty()){
						
						list.addAll(BWTestExecutor.INSTANCE.getMockActivityList());
						BWTestExecutor.INSTANCE.getMockActivityList().clear();
					}
					
					//set skipinit system properties
					if(BWTestExecutor.INSTANCE.isSkipInitMainProcessActivities())
						list.add("-Dbw.unittest.skipinit.mainprocessactivities=true");
					
					if(BWTestExecutor.INSTANCE.isSkipInitAllNonTestProcessActivities())
						list.add("-Dbw.unittest.skipinit.allnontestprocessactivities=true");
					
					if(BWTestExecutor.INSTANCE.isIndependentComponentStartup()) {
						list.add("-Dbw.independent.component.startup=true");
					}
					
				}

				if( currentLine.contains("%%CONFIG_DIR%%"))
				{
					currentLine = currentLine.replace("%%CONFIG_DIR%%", BWTestConfig.INSTANCE.getConfigDir().toString().replace("\\", "/") );
				}
				if( currentLine.contains("%%ENGINE_DEBUG_PORT%%"))
				{
					currentLine = currentLine.replace("%%ENGINE_DEBUG_PORT%%", String.valueOf(BWTestExecutor.INSTANCE.getEngineDebugPort()) );
				}
				if( currentLine.equals("-dev"))
				{
					if( isDev)
					{
						list.add(currentLine);
						list.add( "file:" + file.toString());
					} else {
						list.add(currentLine);
						list.add( "file:" + BWTestConfig.INSTANCE.getConfigDir().toString().replace("\\", "/") + "/dev.properties");
					}
					continue;

				}
				if (currentLine.equals("-classpath")) {
					if(customPropertyList!= null && !customPropertyList.isEmpty()){
						list.addAll(customPropertyList);					
					}
				}
				list.add(currentLine);
				
			}

		}
		
		catch(Exception e )
		{
			e.printStackTrace();
		}
		finally
		{
			try {
				if( reader != null )
				{
					reader.close();	
				}

			} catch (IOException e) {
				e.printStackTrace();
			}
		}
		return list;
	}

	/** The engine property that opens the BW debugger port that TIBCO Business Studio's BW debugger connects to. */
	static final String BW_DEBUGGER_PORT_PROPERTY = "debugger.jmx.port.Main";

	/** The engine property for how long, in seconds, the engine waits for each test's job. */
	static final String TEST_PROCESS_TIMEOUT_PROPERTY = "bw.unit.processtimeout";

	/** Each test's job wait while a BW debugger can hold a job at a breakpoint. */
	static final int BW_DEBUGGER_TEST_PROCESS_TIMEOUT_SECONDS = 600;

	/**
	 * Returns the engine arguments for bwDebuggerPort: none when the port is 0 or less. Otherwise the BW debugger
	 * port and a longer job wait for each test, leaving out any property that the customArgEngine file already sets.
	 */
	static List<String> bwDebuggerArguments( int bwDebuggerPort, List<String> customArguments )
	{
		List<String> arguments = new ArrayList<String>();
		if( bwDebuggerPort <= 0 )
		{
			return arguments;
		}
		if( !isPropertySet( customArguments, BW_DEBUGGER_PORT_PROPERTY ) )
		{
			arguments.add( "-D" + BW_DEBUGGER_PORT_PROPERTY + "=" + bwDebuggerPort );
		}
		if( !isPropertySet( customArguments, TEST_PROCESS_TIMEOUT_PROPERTY ) )
		{
			arguments.add( "-D" + TEST_PROCESS_TIMEOUT_PROPERTY + "=" + BW_DEBUGGER_TEST_PROCESS_TIMEOUT_SECONDS );
		}
		return arguments;
	}

	/** Whether the arguments set the system property, as -D&lt;property&gt;=value. */
	static boolean isPropertySet( List<String> arguments, String property )
	{
		if( arguments == null )
		{
			return false;
		}
		String prefix = "-D" + property + "=";
		for( String argument : arguments )
		{
			if( argument != null && argument.trim().startsWith( prefix ) )
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Inserts the arguments among the JVM options: just before -classpath, or right after the java command if the
	 * launch arguments have no -classpath.
	 */
	static void insertBeforeClasspath( List<String> launchArguments, List<String> arguments )
	{
		if( arguments.isEmpty() )
		{
			return;
		}
		int classpath = launchArguments.indexOf( "-classpath" );
		launchArguments.addAll( classpath >= 0 ? classpath : Math.min( 1, launchArguments.size() ), arguments );
	}

}
