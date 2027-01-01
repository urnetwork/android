package com.bringyour.network.acceptance;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.system.ErrnoException;
import android.system.OsConstants;
import java.io.IOException;
import java.net.Socket;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Another app that ties its connection to the Wi-Fi, as wireless Android Auto
 * does with the car's: it finds the Wi-Fi network, ties one socket to it
 * (Network.bindSocket) and then its whole process
 * (ConnectivityManager.bindProcessToNetwork), and says what Android answered.
 * No packet is sent.
 *
 * <p>The app leaves itself out of its VPN, so the question has to come from
 * another user id. Android runs this provider as the test APK's own app,
 * outside the instrumentation's process. Like EgressProbeActivity it uses only
 * platform and Java classes: the test APK has no Kotlin runtime of its own.
 */
public final class NetworkTieProvider extends ContentProvider {
    public static final String METHOD_TIE_TO_WIFI = "tieToWifi";
    /** How long to wait for a Wi-Fi network (ms). */
    public static final String ARGUMENT_WIFI_TIMEOUT_MILLIS = "wifiTimeoutMillis";
    /** The user id this ran as. */
    public static final String RESULT_UID = "uid";
    /** Whether there was a Wi-Fi network; the results below are only there with one. */
    public static final String RESULT_HAS_WIFI = "hasWifi";
    /** SOCKET_TIED, or why not: an errno's name (EPERM), or the exception. */
    public static final String RESULT_SOCKET = "socket";
    public static final String SOCKET_TIED = "tied";
    /** Whether Android let the process be tied. */
    public static final String RESULT_PROCESS_TIED = "processTied";

    @Override
    public Bundle call(String method, String argument, Bundle extras) {
        if (!METHOD_TIE_TO_WIFI.equals(method) || extras == null) {
            throw new IllegalArgumentException("unknown call");
        }
        Context context = getContext();
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        Bundle result = new Bundle();
        result.putInt(RESULT_UID, Process.myUid());
        Network wifi = wifiNetwork(manager, extras.getLong(ARGUMENT_WIFI_TIMEOUT_MILLIS));
        result.putBoolean(RESULT_HAS_WIFI, wifi != null);
        if (wifi != null) {
            result.putString(RESULT_SOCKET, tieSocket(wifi));
            boolean processTied = manager.bindProcessToNetwork(wifi);
            manager.bindProcessToNetwork(null);
            result.putBoolean(RESULT_PROCESS_TIED, processTied);
        }
        return result;
    }

    private static Network wifiNetwork(ConnectivityManager manager, long timeoutMillis) {
        final AtomicReference<Network> wifi = new AtomicReference<>();
        final CountDownLatch available = new CountDownLatch(1);
        ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                wifi.compareAndSet(null, network);
                available.countDown();
            }
        };
        // a request leaves VPNs out by itself, and needs no internet
        manager.registerNetworkCallback(
            new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
            callback);
        try {
            available.await(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            manager.unregisterNetworkCallback(callback);
        }
        return wifi.get();
    }

    private static String tieSocket(Network network) {
        try (Socket socket = new Socket()) {
            network.bindSocket(socket);
            return SOCKET_TIED;
        } catch (IOException e) {
            for (Throwable cause = e; cause != null; cause = cause.getCause()) {
                if (cause instanceof ErrnoException) {
                    return OsConstants.errnoName(((ErrnoException) cause).errno);
                }
            }
            return e.toString();
        }
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] arguments, String order) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] arguments) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] arguments) {
        return 0;
    }
}
