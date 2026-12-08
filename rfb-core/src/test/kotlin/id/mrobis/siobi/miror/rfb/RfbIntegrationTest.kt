package id.mrobis.siobi.miror.rfb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class RfbIntegrationTest {

    @Test
    fun fullSessionRfb38WithVncAuthRawCopyRectZrleAndInputEvents() {
        FakeRfbServer(
            serverVersion = RfbVersion.V3_8,
            offeredSecurity = listOf(RfbSecurityType.VNC_AUTH),
            expectedPassword = "siobi99",
            desktopName = "Laptop-Linux-Bos"
        ).use { server ->
            val threeFramesLatch = CountDownLatch(3)
            val client = RfbClient(
                onFrameUpdated = { threeFramesLatch.countDown() }
            )

            try {
                client.connect(
                    RfbConfig(
                        host = "127.0.0.1",
                        port = server.port,
                        password = "siobi99",
                        sharedSession = true,
                        enableZrle = true
                    )
                )

                assertTrue("Harus menerima 3 frame update (Raw, CopyRect, ZRLE)", threeFramesLatch.await(5, TimeUnit.SECONDS))

                val connected = client.state.value as RfbConnectionState.Connected
                assertEquals(RfbVersion.V3_8, connected.negotiatedVersion)
                assertEquals(RfbSecurityType.VNC_AUTH, connected.securityType)
                assertEquals("Laptop-Linux-Bos", connected.desktopName)
                assertEquals(32, connected.width)
                assertEquals(32, connected.height)

                // Verifikasi sesi shared, format 32bpp, dan permintaan incremental setelah full pertama
                assertEquals(true, server.receivedSharedFlag)
                assertEquals(PixelFormat.RGB888_32BPP_LE, server.receivedPixelFormat)
                assertTrue(server.updateRequests.size >= 3)
                assertFalse("Request pertama harus non-incremental", server.updateRequests[0].incremental)
                assertTrue("Request kedua harus incremental", server.updateRequests[1].incremental)

                // Verifikasi hasil piksel:
                // (5,5) dari Raw frame 1 = merah #FF2200
                assertEquals(0xFFFF2200.toInt(), client.framebuffer.getPixel(5, 5))
                // (20,5) dari CopyRect frame 2 = salinan merah #FF2200
                assertEquals(0xFFFF2200.toInt(), client.framebuffer.getPixel(20, 5))
                // (5,20) dari ZRLE frame 3 = hijau #00DD55
                assertEquals(0xFF00DD55.toInt(), client.framebuffer.getPixel(5, 20))

                // Kirim event sentuh/mouse dan keyboard
                client.sendPointerEvent(RfbPointerButton.LEFT, 12, 18)
                client.sendPointerEvent(RfbPointerButton.NONE, 12, 18)
                client.sendKeyTap(X11KeySyms.ESCAPE)

                waitUntil(2000) { server.pointerEvents.size >= 2 && server.keyEvents.size >= 2 }
                assertEquals(RecordedPointerEvent(RfbPointerButton.LEFT, 12, 18), server.pointerEvents[0])
                assertEquals(RecordedPointerEvent(RfbPointerButton.NONE, 12, 18), server.pointerEvents[1])
                assertEquals(RecordedKeyEvent(X11KeySyms.ESCAPE, true), server.keyEvents[0])
                assertEquals(RecordedKeyEvent(X11KeySyms.ESCAPE, false), server.keyEvents[1])
            } finally {
                client.disconnect()
                assertEquals(RfbConnectionState.Disconnected, client.state.value)
            }
        }
    }

    @Test
    fun wrongPasswordProducesReadableErrorState() {
        FakeRfbServer(
            serverVersion = RfbVersion.V3_8,
            offeredSecurity = listOf(RfbSecurityType.VNC_AUTH),
            expectedPassword = "benar"
        ).use { server ->
            val client = RfbClient()
            try {
                client.connect(
                    RfbConfig(
                        host = "127.0.0.1",
                        port = server.port,
                        password = "salah"
                    )
                )

                waitUntil(3000) { client.state.value is RfbConnectionState.Error }
                val err = client.state.value as RfbConnectionState.Error
                assertTrue(
                    "Pesan galat harus memuat alasan dari server: ${err.message}",
                    err.message.contains("Kata sandi salah")
                )
            } finally {
                client.disconnect()
            }
        }
    }

    @Test
    fun rfb37WithNoneSecurityWorksCleanly() {
        FakeRfbServer(
            serverVersion = RfbVersion.V3_7,
            offeredSecurity = listOf(RfbSecurityType.NONE),
            desktopName = "Windows-TightVNC"
        ).use { server ->
            val twoFrames = CountDownLatch(2)
            val client = RfbClient(onFrameUpdated = { twoFrames.countDown() })
            try {
                client.connect(
                    RfbConfig(
                        host = "127.0.0.1",
                        port = server.port,
                        password = null,
                        enableZrle = false
                    )
                )
                assertTrue(twoFrames.await(5, TimeUnit.SECONDS))
                val state = client.state.value as RfbConnectionState.Connected
                assertEquals(RfbVersion.V3_7, state.negotiatedVersion)
                assertEquals(RfbSecurityType.NONE, state.securityType)
                assertEquals(0xFFFF2200.toInt(), client.framebuffer.getPixel(18, 2))
            } finally {
                client.disconnect()
            }
        }
    }

    @Test
    fun rfb33WithVncAuthAndDynamicDesktopResize() {
        FakeRfbServer(
            serverVersion = RfbVersion.V3_3,
            offeredSecurity = listOf(RfbSecurityType.VNC_AUTH),
            expectedPassword = "v33pass",
            enableResizeOnStep4 = true
        ).use { server ->
            val fiveFrames = CountDownLatch(5)
            val client = RfbClient(onFrameUpdated = { fiveFrames.countDown() })
            try {
                client.connect(
                    RfbConfig(
                        host = "127.0.0.1",
                        port = server.port,
                        password = "v33pass"
                    )
                )
                assertTrue("Harus menerima sampai frame ke-5 pasca resize", fiveFrames.await(5, TimeUnit.SECONDS))
                val state = client.state.value as RfbConnectionState.Connected
                assertEquals(RfbVersion.V3_3, state.negotiatedVersion)
                assertEquals(64, state.width)
                assertEquals(48, state.height)
                assertEquals(0xFF1144FF.toInt(), client.framebuffer.getPixel(3, 3))
            } finally {
                client.disconnect()
            }
        }
    }

    @Test
    fun clientRequestsCursorEncodingReceivesCursorShapeAndSendsScrollWheelEvents() {
        FakeRfbServer(
            serverVersion = RfbVersion.V3_8,
            offeredSecurity = listOf(RfbSecurityType.VNC_AUTH),
            expectedPassword = "wayvncpw",
            desktopName = "Hyprland-WayVNC",
            sendCursorOnStep1 = true
        ).use { server ->
            val cursorLatch = CountDownLatch(1)
            val client = RfbClient(
                onCursorUpdated = { shape ->
                    if (shape != null) cursorLatch.countDown()
                }
            )
            try {
                client.connect(
                    RfbConfig(
                        host = "127.0.0.1",
                        port = server.port,
                        password = "wayvncpw"
                    )
                )
                assertTrue("Harus menerima bentuk kursor -239 dari server", cursorLatch.await(5, TimeUnit.SECONDS))
                assertTrue(
                    "SetEncodings harus menyertakan Cursor (-239)",
                    server.receivedEncodings.contains(RfbEncoding.CURSOR)
                )

                val cursor = client.cursorShape.value!!
                assertEquals(3, cursor.width)
                assertEquals(2, cursor.height)
                assertEquals(1, cursor.hotspotX)
                assertEquals(1, cursor.hotspotY)
                assertEquals(0xFFFFFFFF.toInt(), cursor.pixels[0])
                assertEquals(0x00000000, cursor.pixels[1])
                assertEquals(0xFFFFFFFF.toInt(), cursor.pixels[2])
                assertEquals(0x00000000, cursor.pixels[3])
                assertEquals(0xFFFFFFFF.toInt(), cursor.pixels[4])
                assertEquals(0x00000000, cursor.pixels[5])

                // Kirim 4 takik scroll: UP (bit 3 = 8), DOWN (bit 4 = 16), LEFT (bit 5 = 32), RIGHT (bit 6 = 64)
                client.sendScrollWheel(
                    listOf(
                        ScrollDirection.UP,
                        ScrollDirection.DOWN,
                        ScrollDirection.LEFT,
                        ScrollDirection.RIGHT
                    ),
                    10,
                    14
                )
                waitUntil(2000) { server.pointerEvents.size >= 8 }

                assertEquals(RecordedPointerEvent(RfbPointerButton.SCROLL_UP, 10, 14), server.pointerEvents[0])
                assertEquals(RecordedPointerEvent(RfbPointerButton.NONE, 10, 14), server.pointerEvents[1])
                assertEquals(RecordedPointerEvent(RfbPointerButton.SCROLL_DOWN, 10, 14), server.pointerEvents[2])
                assertEquals(RecordedPointerEvent(RfbPointerButton.NONE, 10, 14), server.pointerEvents[3])
                assertEquals(RecordedPointerEvent(RfbPointerButton.SCROLL_LEFT, 10, 14), server.pointerEvents[4])
                assertEquals(RecordedPointerEvent(RfbPointerButton.NONE, 10, 14), server.pointerEvents[5])
                assertEquals(RecordedPointerEvent(RfbPointerButton.SCROLL_RIGHT, 10, 14), server.pointerEvents[6])
                assertEquals(RecordedPointerEvent(RfbPointerButton.NONE, 10, 14), server.pointerEvents[7])
            } finally {
                client.disconnect()
            }
        }
    }

    private fun waitUntil(timeoutMs: Long, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(25)
        }
    }
}
