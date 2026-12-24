package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeviceNameRulesTest {

    @Test
    void acceptsLettersDigitsDashUnderscoreAndDot() {
        assertNull(DeviceNameRules.validate("laptop-1_home.lan", List.of()));
        assertNull(DeviceNameRules.validate("7pc", List.of()));
    }

    @Test
    void refusesAnEmptyName() {
        assertNotNull(DeviceNameRules.validate("", List.of()));
    }

    @Test
    void refusesANameStartingWithPunctuation() {
        assertNotNull(DeviceNameRules.validate("-pc", List.of()));
        assertNotNull(DeviceNameRules.validate(".pc", List.of()));
        assertNotNull(DeviceNameRules.validate("_pc", List.of()));
    }

    @Test
    void refusesCharactersOutsideTheAllowedSet() {
        assertNotNull(DeviceNameRules.validate("my pc", List.of()));
        assertNotNull(DeviceNameRules.validate("pc/1", List.of()));
        assertNotNull(DeviceNameRules.validate("pcé", List.of()));
    }

    @Test
    void allowsSixtyThreeCharactersButNotSixtyFour() {
        assertNull(DeviceNameRules.validate("a".repeat(63), List.of()));
        assertNotNull(DeviceNameRules.validate("a".repeat(64), List.of()));
    }

    @Test
    void refusesANameTakenIgnoringCase() {
        String reason = DeviceNameRules.validate("Laptop", List.of("laptop")).reason();
        assertNotNull(reason);
        assertTrue(reason.contains("already"), reason);
    }
}
