package com.example

import com.example.data.network.RealDelayTester
import com.example.data.parser.Base64Codec
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RealDelayResponseTest {

    @Test
    fun parsesSuccessfulBase64DelayResponse() {
        val raw = Base64Codec.encodeToString("""{"success":true,"data":312,"error":""}""")
        assertEquals(312, RealDelayTester.parseDelayResponse(raw))
    }

    @Test
    fun parsesPlainJsonDelayResponse() {
        assertEquals(85, RealDelayTester.parseDelayResponse("""{"success":true,"data":85}"""))
    }

    @Test
    fun returnsNegativeOneForErrorsAndTimeouts() {
        val err = Base64Codec.encodeToString("""{"success":false,"data":0,"error":"timeout"}""")
        val sentinelTimeout = Base64Codec.encodeToString("""{"success":true,"data":11000,"error":""}""")
        val sentinelError = Base64Codec.encodeToString("""{"success":true,"data":10000,"error":""}""")
        assertEquals(-1, RealDelayTester.parseDelayResponse(err))
        assertEquals(-1, RealDelayTester.parseDelayResponse(sentinelTimeout))
        assertEquals(-1, RealDelayTester.parseDelayResponse(sentinelError))
        assertEquals(-1, RealDelayTester.parseDelayResponse(""))
    }
}
