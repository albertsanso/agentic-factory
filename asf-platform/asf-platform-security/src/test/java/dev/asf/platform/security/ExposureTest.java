package dev.asf.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.net.UnknownHostException;
import org.junit.jupiter.api.Test;

class ExposureTest {

    @Test
    void saysNothingOnLoopback() throws UnknownHostException {
        assertThat(Exposure.warning(InetAddress.getByName("127.0.0.1"), false)).isEmpty();
        assertThat(Exposure.warning(InetAddress.getByName("::1"), false)).isEmpty();
    }

    @Test
    void warnsOnAnotherAddressWithoutTls() throws UnknownHostException {
        assertThat(Exposure.warning(InetAddress.getByName("192.0.2.1"), false))
                .hasValueSatisfying(warning -> assertThat(warning).contains("192.0.2.1", "without TLS"));
        assertThat(Exposure.warning(InetAddress.getByName("0.0.0.0"), false)).isPresent();
        assertThat(Exposure.warning(null, false)).isPresent();
    }

    @Test
    void saysNothingOnAnotherAddressWithTls() throws UnknownHostException {
        assertThat(Exposure.warning(InetAddress.getByName("192.0.2.1"), true)).isEmpty();
        assertThat(Exposure.warning(null, true)).isEmpty();
    }
}
