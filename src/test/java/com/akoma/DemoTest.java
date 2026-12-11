package com.akoma;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DemoTest {

    @Test
    void unknownArgumentIsAUsageErrorAndPrintsNothing() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8);

        int exitCode = Demo.run(new String[] {"--keep"}, out);

        assertEquals(Demo.EXIT_USAGE_OR_SETUP, exitCode);
        assertEquals("", buffer.toString(StandardCharsets.UTF_8));
    }

    @Test
    void moreThanOneArgumentIsAUsageError() {
        PrintStream out =
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);

        assertEquals(Demo.EXIT_USAGE_OR_SETUP,
                Demo.run(new String[] {"--commit", "--commit"}, out));
    }
}
