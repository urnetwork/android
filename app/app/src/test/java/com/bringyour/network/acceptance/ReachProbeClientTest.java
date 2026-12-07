package com.bringyour.network.acceptance;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class ReachProbeClientTest {
    /** A socket that records its connect and serves fixed bytes, then a read timeout or the end. */
    private static final class FixtureSocket extends Socket {
        final List<String> connects = new ArrayList<>();
        final byte[] served;
        final boolean timeoutAfterServed;
        final IOException connectFailure;
        int soTimeout;

        FixtureSocket(byte[] served, boolean timeoutAfterServed, IOException connectFailure) {
            this.served = served;
            this.timeoutAfterServed = timeoutAfterServed;
            this.connectFailure = connectFailure;
        }

        @Override
        public void connect(SocketAddress endpoint, int timeout) throws IOException {
            InetSocketAddress address = (InetSocketAddress) endpoint;
            connects.add(address.getAddress().getHostAddress() + ":" + address.getPort() + "/" + timeout);
            if (connectFailure != null) {
                throw connectFailure;
            }
        }

        @Override
        public void setSoTimeout(int timeout) {
            soTimeout = timeout;
        }

        @Override
        public InputStream getInputStream() {
            return new InputStream() {
                private final ByteArrayInputStream bytes = new ByteArrayInputStream(served);

                @Override
                public int read() throws IOException {
                    int value = bytes.read();
                    if (value < 0 && timeoutAfterServed) {
                        throw new SocketTimeoutException("Read timed out");
                    }
                    return value;
                }
            };
        }

        @Override
        public synchronized void close() {
        }
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }

    @Test
    public void readsTheBannerLineFromTheExactLiteralAndPort() throws Exception {
        FixtureSocket socket = new FixtureSocket(ascii("URNETWORK-LAN-PEER 0f0e\nrest"), false, null);
        String banner = ReachProbeClient.reach("192.0.2.10", 41234, 8_000, () -> socket);
        assertEquals("URNETWORK-LAN-PEER 0f0e", banner);
        assertEquals(List.of("192.0.2.10:41234/8000"), socket.connects);
        assertEquals(8_000, socket.soTimeout);
    }

    @Test
    public void anOpenSilentDestinationAnswersAnEmptyBanner() throws Exception {
        FixtureSocket socket = new FixtureSocket(new byte[0], true, null);
        assertEquals("", ReachProbeClient.reach("192.0.2.10", 443, 1_000, () -> socket));
    }

    @Test
    public void theBannerIsBoundedAndPrintable() throws Exception {
        StringBuilder longBanner = new StringBuilder();
        for (int i = 0; i < 400; i++) {
            longBanner.append('a');
        }
        FixtureSocket bounded = new FixtureSocket(ascii(longBanner.toString()), false, null);
        assertEquals(ReachProbeClient.MAX_BANNER_BYTES, ReachProbeClient.reach("192.0.2.10", 80, 1_000, () -> bounded).length());
        FixtureSocket control = new FixtureSocket(new byte[] {'o', 0x07, 'k', '\r', '\n'}, false, null);
        assertEquals("o?k?", ReachProbeClient.reach("192.0.2.10", 80, 1_000, () -> control));
    }

    @Test
    public void aBlockedConnectIsAnAnswerNotAProbeError() {
        FixtureSocket socket = new FixtureSocket(new byte[0], false, new SocketTimeoutException("connect timed out"));
        assertEquals(
            "ACCEPTANCE_REACH_ERROR=SocketTimeoutException:connect timed out",
            ReachProbeClient.answer("192.0.2.10", 443, 1_000, () -> socket));
        FixtureSocket open = new FixtureSocket(ascii("URNETWORK-LAN-PEER ab\n"), false, null);
        assertEquals(
            "ACCEPTANCE_REACH=URNETWORK-LAN-PEER ab",
            ReachProbeClient.answer("192.0.2.10", 443, 1_000, () -> open));
    }

    @Test
    public void onlyIpv4LiteralsAreReachedSoNoNameIsEverResolved() {
        assertArrayEquals(new byte[] {(byte) 192, 0, 2, 10}, ReachProbeClient.ipv4LiteralBytes("192.0.2.10"));
        assertArrayEquals(new byte[] {10, 0, 2, 2}, ReachProbeClient.ipv4LiteralBytes("10.0.2.2"));
        for (String value : new String[] {null, "", "host.example", "192.0.2.256", "192.0.2", "2001:db8::1", " 10.0.2.2"}) {
            assertNull(value, ReachProbeClient.ipv4LiteralBytes(value));
        }
        List<Integer> created = new ArrayList<>();
        assertThrows(IllegalArgumentException.class, () -> ReachProbeClient.reach("host.example", 80, 1_000, () -> {
            created.add(1);
            return new Socket();
        }));
        assertTrue("a refused request opened a socket", created.isEmpty());
        assertThrows(IllegalArgumentException.class, () -> ReachProbeClient.reach("192.0.2.10", 0, 1_000, Socket::new));
        assertThrows(IllegalArgumentException.class, () -> ReachProbeClient.reach("192.0.2.10", 80, 0, Socket::new));
    }
}
