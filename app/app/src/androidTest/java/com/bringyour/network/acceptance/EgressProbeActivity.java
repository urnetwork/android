package com.bringyour.network.acceptance;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.ResultReceiver;
import android.view.Gravity;
import android.widget.TextView;

/**
 * A deliberately tiny, second-UID data-plane probe for the acceptance test.
 *
 * <p>MainService excludes com.bringyour.network from the VPN, as every Android
 * VPN must do to avoid recursively tunnelling itself. An HTTP request made by
 * the instrumentation process would therefore always use the physical path.
 * This activity is packaged as com.bringyour.network.test and its request is
 * captured by the VPN exactly like traffic from an ordinary installed app.
 *
 * <p>This class intentionally uses only Android platform and Java runtime
 * classes. The instrumentation APK normally omits Kotlin classes supplied by
 * the target APK. Because Android starts this exported activity as the test
 * APK's standalone application rather than inside the instrumentation
 * process, it cannot borrow the target APK's Kotlin runtime.
 */
public final class EgressProbeActivity extends Activity {
    public static final String EXTRA_RESULT_RECEIVER = "com.bringyour.network.acceptance.RESULT_RECEIVER";
    public static final String EXTRA_REQUEST_NONCE = "com.bringyour.network.acceptance.REQUEST_NONCE";
    public static final String EXTRA_FINISH_AFTER_RESULT = "com.bringyour.network.acceptance.FINISH_AFTER_RESULT";
    public static final String EXTRA_FIXED_RESULT = "com.bringyour.network.acceptance.FIXED_RESULT";
    // When positive, a bounded traffic download instead of the address query.
    public static final String EXTRA_TRAFFIC_BYTES = "com.bringyour.network.acceptance.TRAFFIC_BYTES";
    // Acceptance-only, request-scoped and default off. The physical runner sets
    // this only for its already non-qualifying native-loop diagnostic owner.
    public static final String EXTRA_DIAGNOSTIC_WORKER_STACKS = "com.bringyour.network.acceptance.DIAGNOSTIC_WORKER_STACKS";
    // When set, one tcp reach to this IPv4 literal and port instead of the
    // address query (the device checks' lan, shared address and guard probes).
    public static final String EXTRA_REACH_ADDRESS = "com.bringyour.network.acceptance.REACH_ADDRESS";
    public static final String EXTRA_REACH_PORT = "com.bringyour.network.acceptance.REACH_PORT";
    public static final String EXTRA_REACH_TIMEOUT_MILLIS = "com.bringyour.network.acceptance.REACH_TIMEOUT_MILLIS";
    public static final String RESULT_MESSAGE = "message";
    public static final String RESULT_NONCE = "nonce";

    private Thread probe;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        TextView result = new TextView(this);
        result.setGravity(Gravity.CENTER);
        result.setBackgroundColor(Color.BLACK);
        result.setTextColor(Color.WHITE);
        result.setTextSize(18f);
        result.setText("ACCEPTANCE_IP_PENDING");
        setContentView(result);

        String fixedResult = getIntent().getStringExtra(EXTRA_FIXED_RESULT);
        if (fixedResult != null) {
            publish(result, fixedResult);
            return;
        }

        long trafficBytes = getIntent().getLongExtra(EXTRA_TRAFFIC_BYTES, 0);
        boolean diagnosticWorkerStacks = getIntent().getBooleanExtra(EXTRA_DIAGNOSTIC_WORKER_STACKS, false);
        String reachAddress = getIntent().getStringExtra(EXTRA_REACH_ADDRESS);
        int reachPort = getIntent().getIntExtra(EXTRA_REACH_PORT, 0);
        int reachTimeoutMillis = getIntent().getIntExtra(EXTRA_REACH_TIMEOUT_MILLIS, 0);
        probe = new Thread(new Runnable() {
            @Override
            public void run() {
                String message;
                try {
                    if (reachAddress != null) {
                        // a blocked or refused reach is an answer, not a probe error
                        message = ReachProbeClient.answer(reachAddress, reachPort, reachTimeoutMillis);
                    } else if (0 < trafficBytes) {
                        message = "ACCEPTANCE_TRAFFIC_BYTES=" + EgressProbeClient.downloadTraffic(trafficBytes);
                    } else {
                        message = "ACCEPTANCE_IP=" + EgressProbeClient.queryPublicIp(diagnosticWorkerStacks);
                    }
                } catch (Exception error) {
                    String detail = error.getMessage();
                    if (detail == null) {
                        detail = "unknown";
                    }
                    message = "ACCEPTANCE_ERROR="
                        + error.getClass().getSimpleName()
                        + ":"
                        + detail;
                }
                publish(result, message);
            }
        }, "acceptance-egress-probe");
        probe.setDaemon(true);
        probe.start();
    }

    @SuppressWarnings("deprecation")
    private void publish(TextView result, String message) {
        ResultReceiver receiver = getIntent().getParcelableExtra(EXTRA_RESULT_RECEIVER);
        String nonce = getIntent().getStringExtra(EXTRA_REQUEST_NONCE);
        boolean finishAfterResult = getIntent().getBooleanExtra(EXTRA_FINISH_AFTER_RESULT, false);

        // Deliver the acceptance result independently of Activity rendering. A
        // system UI ANR or overlay must not hide a completed network probe from
        // the instrumentation process.
        if (receiver != null) {
            Bundle data = new Bundle();
            data.putString(RESULT_MESSAGE, message);
            data.putString(RESULT_NONCE, nonce);
            receiver.send(Activity.RESULT_OK, data);
        }

        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                result.setText(message);
                if (finishAfterResult) {
                    finish();
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        Thread activeProbe = probe;
        if (activeProbe != null) {
            activeProbe.interrupt();
        }
        super.onDestroy();
    }
}
