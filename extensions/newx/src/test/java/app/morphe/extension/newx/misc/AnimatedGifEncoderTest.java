package app.morphe.extension.newx.misc;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class AnimatedGifEncoderTest {
    @Test
    public void encodesValidLoopingTwoFrameGif89a() throws Exception {
        int width = 8;
        int height = 6;
        int[] frame1 = new int[width * height];
        int[] frame2 = new int[width * height];
        Arrays.fill(frame1, 0xFFFF0000); // red
        Arrays.fill(frame2, 0xFF0000FF); // blue

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        AnimatedGifEncoder encoder = new AnimatedGifEncoder();
        encoder.setRepeat(0);
        encoder.setDelay(70);
        encoder.setQuality(10);
        encoder.start(out);
        encoder.addFramePixels(frame1, width, height);
        encoder.addFramePixels(frame2, width, height);
        encoder.finish();

        byte[] gif = out.toByteArray();
        assertTrue("GIF output unexpectedly small", gif.length > 800);
        assertEquals("GIF89a", new String(gif, 0, 6, StandardCharsets.US_ASCII));
        // Logical screen width & height (little-endian uint16 at bytes 6..9)
        assertEquals(width, (gif[6] & 0xFF) | ((gif[7] & 0xFF) << 8));
        assertEquals(height, (gif[8] & 0xFF) | ((gif[9] & 0xFF) << 8));
        // Trailer byte 0x3B
        assertEquals(0x3B, gif[gif.length - 1] & 0xFF);
        // NETSCAPE2.0 looping application extension present
        String ascii = new String(gif, StandardCharsets.ISO_8859_1);
        assertTrue(ascii.contains("NETSCAPE2.0"));
    }

    @Test
    public void scalesDimensionsAndComputesFrameCountWithinBounds() {
        assertArrayEquals(new int[]{480, 270}, Mp4ToGifConverter.scaledDimensions(1920, 1080, 480));
        assertArrayEquals(new int[]{270, 480}, Mp4ToGifConverter.scaledDimensions(1080, 1920, 480));
        assertArrayEquals(new int[]{320, 240}, Mp4ToGifConverter.scaledDimensions(320, 240, 480));
        assertEquals(15, Mp4ToGifConverter.computeFrameCount(1_000L));
        assertEquals(120, Mp4ToGifConverter.computeFrameCount(30_000L));
        assertEquals(1, Mp4ToGifConverter.computeFrameCount(0L));
    }

    @Test
    public void identifiesGifConversionTargetsOnlyForTweetVideoUrls() {
        String gifUrl = "https://video.twimg.com/tweet_video/AbCdEf123.mp4";
        assertTrue(DownloadRemuxer.isGifConversionTarget(gifUrl, "clip.gif", "image/gif"));
        assertTrue(DownloadRemuxer.isGifConversionTarget(gifUrl, "clip.GIF", null));
        assertFalse(DownloadRemuxer.isGifConversionTarget(gifUrl, "clip.mp4", "video/mp4"));
        assertFalse(DownloadRemuxer.isGifConversionTarget(
                "https://video.twimg.com/ext_tw_video/1/vid/clip.mp4",
                "clip.gif",
                "image/gif"
        ));
    }
}
