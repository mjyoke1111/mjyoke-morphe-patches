package app.morphe.extension.newx.misc;

import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;

import androidx.annotation.Nullable;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/**
 * Converts an X GIF-class MP4 into a looping animated GIF89a file using Android's
 * {@link MediaMetadataRetriever} scaled frame extraction and {@link AnimatedGifEncoder}.
 */
final class Mp4ToGifConverter {
    private static final int TARGET_FPS = 15;
    private static final int MAX_FRAMES = 120;
    private static final int MAX_DIMENSION_PX = 480;
    private static final int MIN_DIMENSION_PX = 16;

    private Mp4ToGifConverter() {
    }

    static void convert(
            File sourceMp4,
            File destinationGif,
            @Nullable StringBuilder report,
            BooleanSupplier cancelled
    ) throws IOException {
        checkCancelled(cancelled);
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(sourceMp4.getAbsolutePath());
            long durationMs = parseLong(
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION),
                    0L
            );
            int rawWidth = parseInt(
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH),
                    0
            );
            int rawHeight = parseInt(
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT),
                    0
            );
            int rotation = parseInt(
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION),
                    0
            );
            if (rotation == 90 || rotation == 270) {
                int tmp = rawWidth;
                rawWidth = rawHeight;
                rawHeight = tmp;
            }
            if (durationMs <= 0L) durationMs = 1_000L;

            int[] targetSize = scaledDimensions(rawWidth, rawHeight, MAX_DIMENSION_PX);
            int frameCount = computeFrameCount(durationMs);
            int frameDelayMs = Math.max(40, (int) Math.round((double) durationMs / frameCount));

            if (report != null) {
                report.append("gif-convert: source=").append(rawWidth).append('x').append(rawHeight)
                        .append(" durationMs=").append(durationMs)
                        .append(" target=").append(targetSize[0]).append('x').append(targetSize[1])
                        .append(" frames=").append(frameCount)
                        .append(" delayMs=").append(frameDelayMs).append('\n');
            }

            AnimatedGifEncoder encoder = new AnimatedGifEncoder();
            encoder.setRepeat(0);
            encoder.setDelay(frameDelayMs);
            encoder.setQuality(10);

            int encodedFrames = 0;
            try (OutputStream output = new BufferedOutputStream(new FileOutputStream(destinationGif), 64 * 1024)) {
                encoder.start(output);
                long stepUs = (durationMs * 1_000L) / frameCount;
                for (int i = 0; i < frameCount; i++) {
                    checkCancelled(cancelled);
                    long timeUs = i * stepUs;
                    Bitmap frame = extractFrame(retriever, timeUs, targetSize[0], targetSize[1]);
                    if (frame == null) continue;
                    try {
                        encoder.addFrame(frame);
                        encodedFrames++;
                    } finally {
                        frame.recycle();
                    }
                }
                if (encodedFrames == 0) {
                    throw new IOException("No decodable frames found in GIF MP4");
                }
                encoder.finish();
            }
            if (report != null) {
                report.append("gif-convert: encoded ").append(encodedFrames)
                        .append(" frames, bytes=").append(destinationGif.length()).append('\n');
            }
        } finally {
            try {
                retriever.release();
            } catch (RuntimeException | IOException ignored) {
            }
        }
    }

    @Nullable
    private static Bitmap extractFrame(
            MediaMetadataRetriever retriever,
            long timeUs,
            int dstWidth,
            int dstHeight
    ) {
        if (dstWidth > 0 && dstHeight > 0) {
            Bitmap scaled = retriever.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST,
                    dstWidth,
                    dstHeight
            );
            if (scaled != null) return scaled;
        }
        return retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST);
    }

    static int[] scaledDimensions(int width, int height, int maxDimension) {
        if (width <= 0 || height <= 0) return new int[]{0, 0};
        if (width <= maxDimension && height <= maxDimension) {
            return new int[]{Math.max(MIN_DIMENSION_PX, width), Math.max(MIN_DIMENSION_PX, height)};
        }
        double scale = (double) maxDimension / Math.max(width, height);
        int scaledW = Math.max(MIN_DIMENSION_PX, (int) Math.round(width * scale));
        int scaledH = Math.max(MIN_DIMENSION_PX, (int) Math.round(height * scale));
        return new int[]{scaledW, scaledH};
    }

    static int computeFrameCount(long durationMs) {
        if (durationMs <= 0L) return 1;
        int desired = (int) Math.round((durationMs / 1000.0) * TARGET_FPS);
        return Math.max(1, Math.min(MAX_FRAMES, desired));
    }

    private static long parseLong(@Nullable String value, long fallback) {
        if (value == null) return fallback;
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static int parseInt(@Nullable String value, int fallback) {
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static void checkCancelled(BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean()) throw new CancellationException("GIF conversion cancelled");
    }
}
