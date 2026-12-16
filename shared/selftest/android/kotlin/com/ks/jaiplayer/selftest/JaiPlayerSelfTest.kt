package com.ks.jaiplayer.selftest

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ks.utility.selftest.SelfTestEnvironment
import com.ks.utility.selftest.SelfTestResult
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The built-in self-test of the phone and Google TV apps (specs/self-test.md): one test that runs the steps of [AndroidFlows]
 * in the `.dev` app's own process (so it can seed its settings and read its state), then prints the one result line to logcat
 * and writes it to `selftest/result.txt` in the app's cache folder. Started by `-Pks.selftest=true`; without it the test is skipped.
 */
@RunWith(AndroidJUnit4::class)
class JaiPlayerSelfTest {
    @Test
    fun selfTest() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        assumeTrue("the self-test runs with -Pks.selftest=true", InstrumentationRegistry.getArguments().getString("ks.selftest") == "true")
        val target = instrumentation.targetContext
        val version = target.packageManager.getPackageInfo(target.packageName, 0).versionName.orEmpty().ifBlank { "0.0.0" }
        val result = SelfTestResult(
            "ks-jaiplayer", SelfTestResult.platform(), version,
            heartbeat = { Log.i("KS_SELFTEST", it) },
            // `logcat -v raw` then shows the line itself, and the CI greps `^KS_SELFTEST `.
            stdout = { Log.i("KS_SELFTEST", it) },
        )
        val env = SelfTestEnvironment.read(mapOf("KS_SELFTEST" to "1"), defaultTimeoutSeconds = 240)!!
        val out = File(target.cacheDir, "selftest/result.txt")
        out.delete()
        val failure = AndroidFlows(instrumentation, result).use { flows -> flows.runAll(env.timeoutMillis) }
        if (failure == null) {
            result.pass(out)
        } else {
            result.fail(failure.step, failure.reason, out)
            throw AssertionError("self-test step ${failure.step}: ${failure.reason}")
        }
    }
}
