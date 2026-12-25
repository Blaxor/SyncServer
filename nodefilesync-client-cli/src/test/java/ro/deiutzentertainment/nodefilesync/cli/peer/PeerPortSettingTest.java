package ro.deiutzentertainment.nodefilesync.cli.peer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import ro.deiutzentertainment.nodefilesync.core.error.SettingException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The port that other devices connect to, as set in the environment. */
class PeerPortSettingTest {

    private static int port(String text) {
        return PeerServer.portFromEnvironment(Map.of(PeerServer.PORT_VARIABLE, text)::get);
    }

    @Test
    void thePortIs7444WhenNoneIsSet() {
        assertEquals(7444, PeerServer.portFromEnvironment(name -> null));
        assertEquals(7444, port(" "));
    }

    @Test
    void theEnvironmentSetsThePort() {
        assertEquals(1, port("1"));
        assertEquals(9000, port(" 9000 "));
        assertEquals(65535, port("65535"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"any", "0", "-1", "65536", "99999999999"})
    void aValueThatIsNotAPortIsRefusedByName(String text) {
        SettingException e = assertThrows(SettingException.class, () -> port(text));

        assertTrue(e.getMessage().contains(PeerServer.PORT_VARIABLE), e.getMessage());
        assertTrue(e.getMessage().contains(text), e.getMessage());
    }
}
