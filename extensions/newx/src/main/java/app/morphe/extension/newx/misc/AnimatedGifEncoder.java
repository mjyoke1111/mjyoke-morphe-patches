/*
 * Pure-Java GIF89a animated encoder with NeuQuant palette quantization and LZW compression.
 * Inspired by standard GIF89a encoders and Piel-M/piko-gif-patch (GPL-3.0).
 */

package app.morphe.extension.newx.misc;

import android.graphics.Bitmap;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Encodes a sequence of frames into a looping GIF89a stream. */
final class AnimatedGifEncoder {
    private static final int COLOR_DEPTH = 8;
    private static final int PALETTE_SIZE = 7; // 2^(7+1) = 256 colors

    private OutputStream out;
    private int width;
    private int height;
    private int delayCs = 7; // 70ms default
    private int repeat = 0; // infinite loop
    private int sampleFactor = 10;
    private boolean started;
    private boolean firstFrame = true;

    void setDelay(int millis) {
        delayCs = Math.max(2, Math.round(millis / 10f));
    }

    void setRepeat(int count) {
        repeat = Math.max(0, count);
    }

    void setQuality(int quality) {
        sampleFactor = Math.max(1, Math.min(30, quality));
    }

    void start(OutputStream output) throws IOException {
        if (output == null) throw new IOException("GIF output stream is null");
        out = output;
        started = true;
        firstFrame = true;
        out.write("GIF89a".getBytes(StandardCharsets.US_ASCII));
    }

    void addFrame(Bitmap bitmap) throws IOException {
        if (!started || bitmap == null) throw new IOException("GIF encoder is not ready");
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int[] argb = new int[w * h];
        bitmap.getPixels(argb, 0, w, 0, 0, w, h);
        addFramePixels(argb, w, h);
    }

    void addFramePixels(int[] argb, int frameWidth, int frameHeight) throws IOException {
        if (!started) throw new IOException("GIF encoder not started");
        if (frameWidth <= 0 || frameHeight <= 0 || argb == null || argb.length < frameWidth * frameHeight) {
            throw new IOException("Invalid GIF frame dimensions");
        }
        if (firstFrame) {
            width = frameWidth;
            height = frameHeight;
        }

        int pixelCount = frameWidth * frameHeight;
        byte[] bgr = new byte[pixelCount * 3];
        for (int i = 0, j = 0; i < pixelCount; i++) {
            int c = argb[i];
            bgr[j++] = (byte) (c & 0xFF);
            bgr[j++] = (byte) ((c >> 8) & 0xFF);
            bgr[j++] = (byte) ((c >> 16) & 0xFF);
        }

        NeuQuant quant = new NeuQuant(bgr, bgr.length, sampleFactor);
        byte[] colorTab = quant.process();
        byte[] indexed = new byte[pixelCount];
        for (int i = 0, j = 0; i < pixelCount; i++) {
            int b = bgr[j++] & 0xFF;
            int g = bgr[j++] & 0xFF;
            int r = bgr[j++] & 0xFF;
            indexed[i] = (byte) quant.map(b, g, r);
        }

        if (firstFrame) {
            writeLogicalScreenDescriptor();
            writePalette(colorTab);
            writeNetscapeExtension();
        }
        writeGraphicControlExtension();
        writeImageDescriptor(frameWidth, frameHeight, !firstFrame);
        if (!firstFrame) {
            writePalette(colorTab);
        }
        new LzwEncoder(frameWidth, frameHeight, indexed, COLOR_DEPTH).encode(out);
        firstFrame = false;
    }

    void finish() throws IOException {
        if (!started) return;
        started = false;
        out.write(0x3B); // GIF trailer
        out.flush();
    }

    private void writeLogicalScreenDescriptor() throws IOException {
        writeShort(width);
        writeShort(height);
        out.write(0x80 | 0x70 | PALETTE_SIZE); // Global color table, 8-bit color res, 256 colors
        out.write(0); // background color index
        out.write(0); // pixel aspect ratio
    }

    private void writePalette(byte[] colorTab) throws IOException {
        out.write(colorTab, 0, colorTab.length);
        int pad = (3 * 256) - colorTab.length;
        for (int i = 0; i < pad; i++) out.write(0);
    }

    private void writeNetscapeExtension() throws IOException {
        out.write(0x21); // extension introducer
        out.write(0xFF); // application extension label
        out.write(11); // block size
        out.write("NETSCAPE2.0".getBytes(StandardCharsets.US_ASCII));
        out.write(3); // sub-block size
        out.write(1); // loop sub-block id
        writeShort(repeat);
        out.write(0); // block terminator
    }

    private void writeGraphicControlExtension() throws IOException {
        out.write(0x21); // extension introducer
        out.write(0xF9); // graphic control label
        out.write(4); // block size
        out.write(0); // disposal=none, no transparency
        writeShort(delayCs);
        out.write(0); // transparent color index
        out.write(0); // block terminator
    }

    private void writeImageDescriptor(int frameWidth, int frameHeight, boolean localPalette)
            throws IOException {
        out.write(0x2C); // image separator
        writeShort(0); // left
        writeShort(0); // top
        writeShort(frameWidth);
        writeShort(frameHeight);
        out.write(localPalette ? (0x80 | PALETTE_SIZE) : 0);
    }

    private void writeShort(int value) throws IOException {
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
    }

    /** Standard variable-length GIF LZW compressor (up to 12-bit codes). */
    private static final class LzwEncoder {
        private static final int EOF = -1;
        private static final int BITS = 12;
        private static final int HSIZE = 5003;
        private static final int[] MASKS = {
                0x0000, 0x0001, 0x0003, 0x0007, 0x000F, 0x001F, 0x003F, 0x007F, 0x00FF,
                0x01FF, 0x03FF, 0x07FF, 0x0FFF, 0x1FFF, 0x3FFF, 0x7FFF, 0xFFFF
        };

        private final int imgW;
        private final int imgH;
        private final byte[] pixArray;
        private final int initCodeSize;

        private int remaining;
        private int curPixel;

        private int nBits;
        private int maxCode;
        private final int[] htab = new int[HSIZE];
        private final int[] codetab = new int[HSIZE];
        private int freeEnt;
        private boolean clearFlag;
        private int gInitBits;
        private int clearCode;
        private int eofCode;

        private int curAccum;
        private int curBits;
        private int aCount;
        private final byte[] accum = new byte[256];

        LzwEncoder(int width, int height, byte[] pixels, int colorDepth) {
            imgW = width;
            imgH = height;
            pixArray = pixels;
            initCodeSize = Math.max(2, colorDepth);
        }

        void encode(OutputStream out) throws IOException {
            out.write(initCodeSize);
            remaining = imgW * imgH;
            curPixel = 0;
            compress(initCodeSize + 1, out);
            out.write(0); // zero-length sub-block terminator
        }

        private void compress(int initBits, OutputStream out) throws IOException {
            gInitBits = initBits;
            clearFlag = false;
            nBits = gInitBits;
            maxCode = (1 << nBits) - 1;

            clearCode = 1 << (initBits - 1);
            eofCode = clearCode + 1;
            freeEnt = clearCode + 2;
            aCount = 0;

            int ent = nextPixel();
            int hshift = 0;
            for (int fcode = HSIZE; fcode < 65536; fcode *= 2) hshift++;
            hshift = 8 - hshift;

            Arrays.fill(htab, -1);
            output(clearCode, out);

            int c;
            outer:
            while ((c = nextPixel()) != EOF) {
                int fcode = (c << BITS) + ent;
                int i = (c << hshift) ^ ent;
                if (htab[i] == fcode) {
                    ent = codetab[i];
                    continue;
                }
                if (htab[i] >= 0) {
                    int disp = HSIZE - i;
                    if (i == 0) disp = 1;
                    do {
                        if ((i -= disp) < 0) i += HSIZE;
                        if (htab[i] == fcode) {
                            ent = codetab[i];
                            continue outer;
                        }
                    } while (htab[i] >= 0);
                }
                output(ent, out);
                ent = c;
                if (freeEnt < (1 << BITS)) {
                    codetab[i] = freeEnt++;
                    htab[i] = fcode;
                } else {
                    Arrays.fill(htab, -1);
                    freeEnt = clearCode + 2;
                    clearFlag = true;
                    output(clearCode, out);
                }
            }
            output(ent, out);
            output(eofCode, out);
        }

        private int nextPixel() {
            if (remaining == 0) return EOF;
            remaining--;
            return pixArray[curPixel++] & 0xFF;
        }

        private void output(int code, OutputStream out) throws IOException {
            curAccum &= MASKS[curBits];
            if (curBits > 0) {
                curAccum |= (code << curBits);
            } else {
                curAccum = code;
            }
            curBits += nBits;

            while (curBits >= 8) {
                charOut((byte) (curAccum & 0xFF), out);
                curAccum >>= 8;
                curBits -= 8;
            }

            if (freeEnt > maxCode || clearFlag) {
                if (clearFlag) {
                    nBits = gInitBits;
                    maxCode = (1 << nBits) - 1;
                    clearFlag = false;
                } else {
                    nBits++;
                    maxCode = nBits == BITS ? (1 << BITS) : (1 << nBits) - 1;
                }
            }

            if (code == eofCode) {
                while (curBits > 0) {
                    charOut((byte) (curAccum & 0xFF), out);
                    curAccum >>= 8;
                    curBits -= 8;
                }
                flushChar(out);
            }
        }

        private void charOut(byte c, OutputStream out) throws IOException {
            accum[aCount++] = c;
            if (aCount >= 254) flushChar(out);
        }

        private void flushChar(OutputStream out) throws IOException {
            if (aCount > 0) {
                out.write(aCount);
                out.write(accum, 0, aCount);
                aCount = 0;
            }
        }
    }
}
