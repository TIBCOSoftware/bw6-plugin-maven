package com.tibco.bw.maven.plugin.test.setuplocal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Tests the bwDebuggerPort option of the bwtest goal: the engine arguments it adds, where they go on the engine's
 * command line, the engine startup wait and the port checks.
 */
public class BWDebuggerPortTest {

	@Test
	public void noArgumentsWhenThePortIsOff() {
		assertTrue(EngineLaunchConfigurator.bwDebuggerArguments(0, null).isEmpty());
		assertTrue(EngineLaunchConfigurator.bwDebuggerArguments(-1, Arrays.asList("-Dx=1")).isEmpty());
	}

	@Test
	public void portAndLongerJobWaitWhenThePortIsSet() {
		List<String> expected = Arrays.asList("-Ddebugger.jmx.port.Main=9190", "-Dbw.unit.processtimeout=600");
		assertEquals(expected, EngineLaunchConfigurator.bwDebuggerArguments(9190, null));
		assertEquals(expected, EngineLaunchConfigurator.bwDebuggerArguments(9190, Collections.<String>emptyList()));
	}

	@Test
	public void customArgEngineSettingsWin() {
		assertEquals(Arrays.asList("-Ddebugger.jmx.port.Main=9190"),
				EngineLaunchConfigurator.bwDebuggerArguments(9190, Arrays.asList("-Xmx1g", " -Dbw.unit.processtimeout=1200")));
		assertEquals(Arrays.asList("-Dbw.unit.processtimeout=600"),
				EngineLaunchConfigurator.bwDebuggerArguments(9190, Arrays.asList("-Ddebugger.jmx.port.Main=9300")));
		// A property whose name only starts the same way is a different property.
		assertEquals(2, EngineLaunchConfigurator.bwDebuggerArguments(9190, Arrays.asList("-Dbw.unit.processtimeoutMax=5")).size());
	}

	@Test
	public void propertyIsSetOnlyAsDashDNameEquals() {
		assertFalse(EngineLaunchConfigurator.isPropertySet(null, "a.b"));
		assertTrue(EngineLaunchConfigurator.isPropertySet(Arrays.asList("-Da.b=1"), "a.b"));
		assertFalse(EngineLaunchConfigurator.isPropertySet(Arrays.asList("-Da.bc=1", "a.b=1", null), "a.b"));
	}

	@Test
	public void argumentsGoJustBeforeClasspath() {
		List<String> launch = new ArrayList<String>(Arrays.asList("java.exe", "-Xmx2048m", "-Dcustom=1", "-classpath",
				"launcher.jar", "org.eclipse.equinox.launcher.Main", "-dev"));
		EngineLaunchConfigurator.insertBeforeClasspath(launch, Arrays.asList("-Dx=1", "-Dy=2"));
		assertEquals(Arrays.asList("java.exe", "-Xmx2048m", "-Dcustom=1", "-Dx=1", "-Dy=2", "-classpath",
				"launcher.jar", "org.eclipse.equinox.launcher.Main", "-dev"), launch);
	}

	@Test
	public void argumentsGoAfterJavaWithoutClasspath() {
		List<String> launch = new ArrayList<String>(Arrays.asList("java.exe", "Main"));
		EngineLaunchConfigurator.insertBeforeClasspath(launch, Arrays.asList("-Dx=1"));
		assertEquals(Arrays.asList("java.exe", "-Dx=1", "Main"), launch);

		List<String> empty = new ArrayList<String>();
		EngineLaunchConfigurator.insertBeforeClasspath(empty, Arrays.asList("-Dx=1"));
		assertEquals(Arrays.asList("-Dx=1"), empty);
	}

	@Test
	public void launchUnchangedWhenThePortIsOff() {
		List<String> launch = new ArrayList<String>(Arrays.asList("java.exe", "-classpath", "cp", "Main"));
		EngineLaunchConfigurator.insertBeforeClasspath(launch, EngineLaunchConfigurator.bwDebuggerArguments(0, null));
		assertEquals(Arrays.asList("java.exe", "-classpath", "cp", "Main"), launch);
	}

	@Test
	public void startupWaitGetsTenMoreMinutesWithTheDebugger() {
		assertEquals(2, BWTestExecutor.effectiveStartupWaitTime(2, 0));
		assertEquals(12, BWTestExecutor.effectiveStartupWaitTime(2, 9190));
		assertEquals(25, BWTestExecutor.effectiveStartupWaitTime(15, 9190));
	}

	@Test
	public void portChecks() {
		assertNull(BWTestExecutor.bwDebuggerPortProblem(0, 8090));
		assertNull(BWTestExecutor.bwDebuggerPortProblem(9190, 8090));
		assertNotNull(BWTestExecutor.bwDebuggerPortProblem(8090, 8090));
		assertNotNull(BWTestExecutor.bwDebuggerPortProblem(-1, 8090));
		assertNotNull(BWTestExecutor.bwDebuggerPortProblem(65536, 8090));
	}
}
