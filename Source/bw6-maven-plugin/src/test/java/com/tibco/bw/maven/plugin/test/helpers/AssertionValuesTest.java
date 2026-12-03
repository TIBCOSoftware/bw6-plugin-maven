package com.tibco.bw.maven.plugin.test.helpers;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.tibco.bw.maven.plugin.test.dto.AssertionResultDTO;

/**
 * Tests for AMBW-60033 : the expected and actual values shown for a failed assertion are values, never an XPath
 * expression, both for runtimes that report them and for older runtimes.
 */
public class AssertionValuesTest {

	@Test
	public void goldLiteralsAreRecognised() {
		assertEquals("My Life and Times1", AssertionValues.goldLiteral("'My Life and Times1'"));
		assertEquals("It's", AssertionValues.goldLiteral("\"It's\""));
		assertEquals("It's", AssertionValues.goldLiteral("'It''s'"));
		assertEquals("30", AssertionValues.goldLiteral("30"));
		assertEquals("-1.5e3", AssertionValues.goldLiteral("-1.5e3"));
		assertEquals("true", AssertionValues.goldLiteral("xsd:boolean(1)"));
		assertEquals("false", AssertionValues.goldLiteral("xsd:boolean(0)"));
		assertEquals("true", AssertionValues.goldLiteral("true()"));
		assertEquals("2024-01-31", AssertionValues.goldLiteral("xsd:date('2024-01-31')"));
		assertEquals("", AssertionValues.goldLiteral("''"));
	}

	@Test
	public void xpathAndFunctionsAreNotLiterals() {
		assertNull(AssertionValues.goldLiteral("$Start/name"));
		assertNull(AssertionValues.goldLiteral("concat('a','b')"));
		assertNull(AssertionValues.goldLiteral("fn:concat('a','b')"));
		assertNull(AssertionValues.goldLiteral("current-date()"));
		assertNull(AssertionValues.goldLiteral("'a' , 'b'"));
		assertNull(AssertionValues.goldLiteral(null));
	}

	@Test
	public void comparisonIsSplitAtItsTopLevelEqualsSign() {
		assertArrayEquals(new String[] { "$Mapper1/ns:Title", "'My Life'" }, AssertionValues.splitComparison("$Mapper1/ns:Title='My Life'"));
		assertArrayEquals(new String[] { "$M/item[@type='a=b']/value", "'5'" }, AssertionValues.splitComparison("$M/item[@type='a=b']/value='5'"));
		assertArrayEquals(new String[] { "concat($M/a,'=')", "'x='" }, AssertionValues.splitComparison("concat($M/a,'=')='x='"));
		assertNull(AssertionValues.splitComparison("deep-equal($activityTestInput,$AssertType)"));
		assertNull(AssertionValues.splitComparison("$M/a != 'x'"));
		assertNull(AssertionValues.splitComparison(null));
	}

	@Test
	public void comparedElementIsTheLastStepOfTheTestInput() {
		assertEquals("ns:Title", AssertionValues.elementName("$Mapper1/ns:Title"));
		assertEquals("name", AssertionValues.elementName("string-length($Mapper/name)"));
		assertEquals("value", AssertionValues.elementName("$M/item[@type='a/b']/value"));
		assertEquals("a", AssertionValues.elementName("$M/a/text()"));
		assertEquals("name", AssertionValues.elementName("substring($M/name, 1, 3)"));
		assertEquals("@id", AssertionValues.elementName("$M/order/@id"));
		assertEquals("Mapper", AssertionValues.elementName("$Mapper"));
	}

	@Test
	public void elementTextIgnoresPrefixesAndUnescapes() {
		String output = "<tns:Book xmlns:tns=\"urn:x\" id=\"7\"><tns:Title lang=\"en\">Smith &amp; Sons</tns:Title><Empty/></tns:Book>";
		assertEquals("Smith & Sons", AssertionValues.elementText(output, "ns:Title"));
		assertEquals("", AssertionValues.elementText(output, "Empty"));
		assertEquals("7", AssertionValues.elementText(output, "@id"));
		assertEquals("a, b", AssertionValues.elementText("<r><i>a</i><i>b</i></r>", "i"));
		assertNull(AssertionValues.elementText(output, "Author"));
		// a longer name that starts with the same characters is another element
		assertNull(AssertionValues.elementText("<TitleText>x</TitleText>", "Title"));
	}

	@Test
	public void valuesReportedByTheRuntimeAreShownAsTheyAre() {
		AssertionResultDTO row = row("Primitive");
		row.setExpected("USD");
		row.setActual("");
		row.setGoldInput("<currency>XYZ</currency>");
		row.setActivityOutput("<order><currency>EUR</currency></order>");
		assertTrue(AssertionValues.hasCheckValues(row));
		assertEquals("USD", AssertionValues.expected(row));
		assertEquals("", AssertionValues.actual(row));
	}

	@Test
	public void legacyPrimitiveValuesComeFromTheGoldValueAndTheActivityOutput() {
		AssertionResultDTO row = row("Primitive");
		row.setGoldInput("<ns:Title>My Life and Times1</ns:Title>");
		row.setStartElementNameTag("<ns:Title>");
		row.setEndElementNameTag("</ns:Title>");
		row.setActivityOutput("<tns:Book xmlns:tns=\"urn:x\"><tns:Title>My Life</tns:Title></tns:Book>");
		assertFalse(AssertionValues.hasCheckValues(row));
		assertEquals("My Life and Times1", AssertionValues.expected(row));
		assertEquals("My Life", AssertionValues.actual(row));

		// the activity output does not contain the compared element
		row.setActivityOutput("<tns:Book xmlns:tns=\"urn:x\"/>");
		assertEquals(AssertionValues.NOT_AVAILABLE, AssertionValues.actual(row));

		// a plain value is the actual value
		row.setActivityOutput("42");
		assertEquals("42", AssertionValues.actual(row));
	}

	@Test
	public void activityAssertionValuesAreTheOutputs() {
		AssertionResultDTO row = row("ActivityWithGoldFile");
		row.setGoldInput("<Order><status>ACCEPTED</status></Order>");
		row.setActivityOutput("<Order><status>REJECTED</status></Order>");
		assertEquals("<Order><status>ACCEPTED</status></Order>", AssertionValues.expected(row));
		assertEquals("<Order><status>REJECTED</status></Order>", AssertionValues.actual(row));
		assertEquals(AssertionValues.NOT_AVAILABLE, AssertionValues.expected(row("Activity")));
	}

	private static AssertionResultDTO row(String mode) {
		AssertionResultDTO row = new AssertionResultDTO();
		row.setActivityName("Mapper");
		row.setAssertionStatus("failed");
		row.setAssertionMode(mode);
		return row;
	}
}
