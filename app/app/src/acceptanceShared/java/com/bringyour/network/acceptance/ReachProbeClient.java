package com.bringyour.network.acceptance;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One tcp connection from the probe's uid to an IPv4 literal, for the device
 * checks (DeviceChecksAcceptanceTest): whether the destination answers at all,
 * and the first line it sends, so the lan peer's nonce proves which host
 * answered. The literal is parsed here into its four bytes, so no name is ever
 * resolved (Android's InetAddress.getByName looks a malformed literal up as a
 * name) and the route under test is the only path the connection can take.
 *
 * <p>Java only: EgressProbeActivity runs it in the test APK's standalone
 * process, which has no Kotlin runtime.
 */
final class ReachProbeClient {
    /** A protocol bound on the banner line, not a tunable. */
    static final int MAX_BANNER_BYTES = 160;
    /** The probe's answers (DeviceChecks.kt parseReachMessage reads them). */
    static final String RESULT_PREFIX = "ACCEPTANCE_REACH=";
    static final String ERROR_PREFIX = "ACCEPTANCE_REACH_ERROR=";

    private static final Pattern IPV4_LITERAL = Pattern.compile("([0-9]{1,3})\\.([0-9]{1,3})\\.([0-9]{1,3})\\.([0-9]{1,3})");

    interface SocketFactory {
        Socket create() throws IOException;
    }

    private ReachProbeClient() {
    }

    /** The probe's one-line answer: the banner it read, or why no connection opened. */
    static String answer(String address, int port, int timeoutMillis) {
        return answer(address, port, timeoutMillis, Socket::new);
    }

    static String answer(String address, int port, int timeoutMillis, SocketFactory socketFactory) {
        try {
            return RESULT_PREFIX + reach(address, port, timeoutMillis, socketFactory);
        } catch (Exception error) {
            String detail = error.getMessage();
            if (detail == null) {
                detail = "unknown";
            }
            return ERROR_PREFIX + error.getClass().getSimpleName() + ":" + detail;
        }
    }

    /**
     * Connects within the timeout and reads the first line within the same
     * timeout again. A destination that accepts and stays silent answers an
     * empty banner. A refused, blocked, unreachable or timed out connection
     * throws.
     */
    static String reach(String address, int port, int timeoutMillis, SocketFactory socketFactory)
            throws IOException {
        byte[] addressBytes = ipv4LiteralBytes(address);
        if (addressBytes == null) {
            throw new IllegalArgumentException("reach takes an IPv4 literal");
        }
        if (port < 1 || 65535 < port) {
            throw new IllegalArgumentException("reach port out of range");
        }
        if (timeoutMillis <= 0) {
            throw new IllegalArgumentException("reach timeout must be positive");
        }
        InetAddress destination = InetAddress.getByAddress(addressBytes);
        try (Socket socket = socketFactory.create()) {
            socket.connect(new InetSocketAddress(destination, port), timeoutMillis);
            socket.setSoTimeout(timeoutMillis);
            return readBanner(socket.getInputStream());
        }
    }

    /** Up to the first newline, the end of the stream, a read timeout or the bound; printable ASCII. */
    static String readBanner(InputStream input) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            while (bytes.size() < MAX_BANNER_BYTES) {
                int value = input.read();
                if (value < 0 || value == '\n') {
                    break;
                }
                bytes.write(value);
            }
        } catch (SocketTimeoutException silent) {
            // connected, and nothing sent within the timeout: an open, silent destination
        }
        String text = new String(bytes.toByteArray(), StandardCharsets.US_ASCII);
        return text.replaceAll("[^\\x20-\\x7e]", "?").trim();
    }

    /** The four bytes of a dotted IPv4 literal with octets 0-255, or null. */
    static byte[] ipv4LiteralBytes(String address) {
        if (address == null) {
            return null;
        }
        Matcher matcher = IPV4_LITERAL.matcher(address);
        if (!matcher.matches()) {
            return null;
        }
        byte[] bytes = new byte[4];
        for (int i = 0; i < 4; i++) {
            int octet = Integer.parseInt(matcher.group(i + 1));
            if (255 < octet) {
                return null;
            }
            bytes[i] = (byte) octet;
        }
        return bytes;
    }
}
