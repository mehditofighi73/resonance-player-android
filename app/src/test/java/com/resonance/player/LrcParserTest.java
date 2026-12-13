package com.resonance.player;

import org.junit.Test;
import java.util.ArrayList;
import static org.junit.Assert.*;

public class LrcParserTest {
    @Test public void parsesSingleTimestampAndFraction() {
        ArrayList<LrcParser.Line> lines = LrcParser.parse("[01:02.35]Hello");
        assertEquals(1, lines.size());
        assertEquals(62350L, lines.get(0).timestampMillis);
        assertEquals("Hello", lines.get(0).text);
    }

    @Test public void expandsMultipleTimestampsOnOneLine() {
        ArrayList<LrcParser.Line> lines = LrcParser.parse("[00:01.00][00:02.50]Repeated lyric");
        assertEquals(2, lines.size());
        assertEquals(1000L, lines.get(0).timestampMillis);
        assertEquals(2500L, lines.get(1).timestampMillis);
        assertEquals("Repeated lyric", lines.get(0).text);
        assertEquals("Repeated lyric", lines.get(1).text);
    }

    @Test public void sortsOutOfOrderLines() {
        ArrayList<LrcParser.Line> lines = LrcParser.parse("[00:09]Later\n[00:02]Earlier");
        assertEquals("Earlier", lines.get(0).text);
        assertEquals("Later", lines.get(1).text);
    }

    @Test public void ignoresInvalidSeconds() {
        ArrayList<LrcParser.Line> lines = LrcParser.parse("[00:77]Invalid\n[00:10]Valid");
        assertEquals(1, lines.size());
        assertEquals("Valid", lines.get(0).text);
    }

    @Test public void preservesPlainTextWithoutTimestamps() {
        ArrayList<LrcParser.Line> lines = LrcParser.parse("Plain lyric");
        assertEquals(1, lines.size());
        assertEquals(-1L, lines.get(0).timestampMillis);
        assertEquals("Plain lyric", lines.get(0).text);
    }
}
