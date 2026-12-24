package com.example

import com.example.model.ConversionSettings
import com.example.model.VideoCodec
import com.example.model.buildFfmpegCommand
import com.example.model.hardwareDecoderFor
import com.example.model.hardwareEncoderFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The v0.2.11 iPhone-stall fix, at the command level: an iPhone
 * HEVC clip must go through the MediaCodec hardware pipeline
 * first, and the software fallback must not use the old "medium"
 * preset that encoded 4K at a crawl.
 */
class FfmpegCommandTest {

    private fun command(
        settings: ConversionSettings = ConversionSettings(),
        useHardware: Boolean = false,
        inputVideoCodec: String? = null,
    ) = buildFfmpegCommand(
        inputPath = "/tmp/in.mov",
        outputPath = "/tmp/out.mp4",
        startMs = 0L,
        endMs = 25_000L,
        settings = settings,
        useHardware = useHardware,
        inputVideoCodec = inputVideoCodec,
    )

    @Test
    fun hardwarePathUsesMediacodecDecodeAndEncodeForIphoneHevc() {
        val cmd = command(useHardware = true, inputVideoCodec = "hevc")
        assertTrue(cmd.contains("-c:v hevc_mediacodec -i"))
        assertTrue(cmd.contains("-c:v h264_mediacodec"))
        assertFalse(cmd.contains("libx264"))
        // MediaCodec encoders take no x264 preset.
        assertFalse(cmd.contains("-preset"))
        // 10-bit source frames are converted to 8-bit for the encoder.
        assertTrue(cmd.contains("format=yuv420p"))
        assertTrue(cmd.contains("-b:v 5000k"))
    }

    @Test
    fun softwareFallbackIsLibx264VeryfastNotMedium() {
        val cmd = command(useHardware = false, inputVideoCodec = "hevc")
        assertTrue(cmd.contains("-c:v libx264"))
        assertTrue(cmd.contains("-preset veryfast"))
        assertFalse(cmd.contains("-preset medium"))
        assertFalse(cmd.contains("mediacodec"))
    }

    @Test
    fun hardwareFlagDoesNotTouchStreamCopy() {
        val cmd = command(
            settings = ConversionSettings(videoCodec = VideoCodec.COPY),
            useHardware = true,
            inputVideoCodec = "h264",
        )
        assertTrue(cmd.contains("-c:v copy"))
        assertFalse(cmd.contains("mediacodec"))
    }

    @Test
    fun unknownInputCodecGetsHardwareEncoderOnly() {
        val cmd = command(useHardware = true, inputVideoCodec = null)
        assertTrue(cmd.contains("-c:v h264_mediacodec"))
        // No decoder was selected before -i.
        assertEquals(1, cmd.split("-c:v").size - 1)
    }

    @Test
    fun hardwareMappings() {
        assertEquals("h264_mediacodec", hardwareEncoderFor(VideoCodec.H264))
        assertEquals("hevc_mediacodec", hardwareEncoderFor(VideoCodec.H265))
        assertNull(hardwareEncoderFor(VideoCodec.VP9))
        assertNull(hardwareEncoderFor(VideoCodec.COPY))
        assertEquals("hevc_mediacodec", hardwareDecoderFor("hevc"))
        assertEquals("h264_mediacodec", hardwareDecoderFor("h264"))
        assertNull(hardwareDecoderFor("av1"))
        assertNull(hardwareDecoderFor(null))
    }
}
