package com.example.ckencer2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import androidx.annotation.Nullable;

public class ParametricEqView extends View {

    public static class EqBandData {
        public int type; // 0 = LPF, 1 = HPF, 2 = Peak, 3 = Notch
        public float freq;
        public float gainDb;
        public int slope; // 0 = Petite, 1 = Moyenne, 2 = Grande

        public EqBandData(int type, float freq, float gainDb, int slope) {
            this.type = type;
            this.freq = freq;
            this.gainDb = gainDb;
            this.slope = slope;
        }
    }

    public interface OnEqChangeListener {
        void onBandChanged(int bandIndex, int type, float freq, float gainDb, int slope);
        void onBandSelected(int bandIndex);
    }

    private final EqBandData[] bands = new EqBandData[4];
    private int selectedBandIndex = 0;
    private OnEqChangeListener listener;

    private Paint gridPaint;
    private Paint textPaint;
    private Paint curvePaint;
    private Paint fillPaint;
    private Paint nodePaint;
    private Paint nodeRingPaint;
    private Path curvePath;

    private static final float MIN_FREQ = 20.0f;
    private static final float MAX_FREQ = 20000.0f;
    private static final float MIN_GAIN = -24.0f;
    private static final float MAX_GAIN = 24.0f;

    private final int[] nodeColors = new int[]{0xFFFF3B30, 0xFFFF9500, 0xFF34C759, 0xFF007AFF};
    private int activeDraggingNode = -1;

    public ParametricEqView(Context context) {
        super(context);
        init();
    }

    public ParametricEqView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ParametricEqView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        bands[0] = new EqBandData(0, 18000.0f, 0.0f, 1);
        bands[1] = new EqBandData(2, 500.0f, 0.0f, 1);
        bands[2] = new EqBandData(2, 2500.0f, 0.0f, 1);
        bands[3] = new EqBandData(1, 30.0f, 0.0f, 1);

        gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        gridPaint.setColor(0xFF333333);
        gridPaint.setStrokeWidth(1.5f);

        textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(0xFF888888);
        textPaint.setTextSize(22.0f);

        curvePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        curvePaint.setColor(0xFF00E5FF);
        curvePaint.setStyle(Paint.Style.STROKE);
        curvePaint.setStrokeWidth(4.5f);

        fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        fillPaint.setStyle(Paint.Style.FILL);

        nodePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        nodePaint.setStyle(Paint.Style.FILL);

        nodeRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        nodeRingPaint.setStyle(Paint.Style.STROKE);
        nodeRingPaint.setColor(Color.WHITE);
        nodeRingPaint.setStrokeWidth(3.0f);

        curvePath = new Path();
    }

    public void setOnEqChangeListener(OnEqChangeListener listener) {
        this.listener = listener;
    }

    public void setBandData(int index, int type, float freq, float gainDb, int slope) {
        if (index >= 0 && index < 4) {
            bands[index].type = type;
            bands[index].freq = freq;
            bands[index].gainDb = gainDb;
            bands[index].slope = slope;
            invalidate();
        }
    }

    public void setSelectedBand(int index) {
        if (index >= 0 && index < 4) {
            selectedBandIndex = index;
            invalidate();
        }
    }

    public EqBandData getBandData(int index) {
        if (index >= 0 && index < 4) {
            return bands[index];
        }
        return null;
    }

    private float freqToX(float freq, float width) {
        double logMin = Math.log10(MIN_FREQ);
        double logMax = Math.log10(MAX_FREQ);
        double logF = Math.log10(Math.max(MIN_FREQ, Math.min(MAX_FREQ, freq)));
        return (float) (width * (logF - logMin) / (logMax - logMin));
    }

    private float xToFreq(float x, float width) {
        double logMin = Math.log10(MIN_FREQ);
        double logMax = Math.log10(MAX_FREQ);
        double normX = Math.max(0.0, Math.min(1.0, x / width));
        double logF = logMin + normX * (logMax - logMin);
        return (float) Math.pow(10.0, logF);
    }

    private float gainToY(float gainDb, float height) {
        double normG = (gainDb - MIN_GAIN) / (MAX_GAIN - MIN_GAIN);
        return (float) (height * (1.0 - normG));
    }

    private float yToGain(float y, float height) {
        double normG = 1.0 - Math.max(0.0, Math.min(1.0, y / height));
        return (float) (MIN_GAIN + normG * (MAX_GAIN - MIN_GAIN));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float w = getWidth();
        float h = getHeight();

        // 1. Fond
        canvas.drawColor(0xFF1B1F1C);

        // 2. Grille des fréquences & dB
        float[] gridFreqs = new float[]{50, 100, 200, 500, 1000, 2000, 5000, 10000, 20000};
        for (float f : gridFreqs) {
            float x = freqToX(f, w);
            canvas.drawLine(x, 0, x, h, gridPaint);
            String label = f >= 1000 ? (int)(f / 1000) + "k" : (int)f + "";
            canvas.drawText(label, x + 4, h - 8, textPaint);
        }

        float[] gridGains = new float[]{24, 12, 0, -12, -24};
        for (float g : gridGains) {
            float y = gainToY(g, h);
            canvas.drawLine(0, y, w, y, gridPaint);
            String label = (g > 0 ? "+" : "") + (int)g + "dB";
            canvas.drawText(label, 8, y - 4, textPaint);
        }

        // 3. Courbe de réponse en fréquence
        curvePath.reset();
        int steps = 150;
        fillPaint.setShader(new LinearGradient(0, 0, 0, h, 0x4400E5FF, 0x0500E5FF, Shader.TileMode.CLAMP));

        Path fillPath = new Path();
        fillPath.moveTo(0, h);

        for (int i = 0; i <= steps; i++) {
            float x = (w * i) / steps;
            float f = xToFreq(x, w);
            float totalGainDb = calculateTotalGainDbAt(f);
            float y = gainToY(totalGainDb, h);

            if (i == 0) {
                curvePath.moveTo(x, y);
                fillPath.lineTo(x, y);
            } else {
                curvePath.lineTo(x, y);
                fillPath.lineTo(x, y);
            }
        }

        fillPath.lineTo(w, h);
        fillPath.close();

        canvas.drawPath(fillPath, fillPaint);
        canvas.drawPath(curvePath, curvePaint);

        // 4. Points de contrôle (1, 2, 3, 4)
        for (int b = 0; b < 4; b++) {
            float nx = freqToX(bands[b].freq, w);
            float ny = gainToY(bands[b].gainDb, h);

            nodePaint.setColor(nodeColors[b]);
            canvas.drawCircle(nx, ny, 16.0f, nodePaint);

            if (b == selectedBandIndex) {
                canvas.drawCircle(nx, ny, 22.0f, nodeRingPaint);
            }

            textPaint.setColor(Color.WHITE);
            textPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(String.valueOf(b + 1), nx, ny + 7.0f, textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setColor(0xFF888888);
        }
    }

    private float calculateTotalGainDbAt(float freqHz) {
        float totalDb = 0.0f;
        float fs = 44100.0f;
        float w = (float) (2.0 * Math.PI * freqHz / fs);
        double cosW = Math.cos(w);
        double sinW = Math.sin(w);

        for (int i = 0; i < 4; i++) {
            EqBandData b = bands[i];
            float f0 = Math.max(20.0f, Math.min(fs * 0.49f, b.freq));
            float Q = 1.8f;
            if (b.slope == 0) Q = 0.707f;
            else if (b.slope == 2) Q = 5.0f;

            float w0 = (float) (2.0 * Math.PI * f0 / fs);
            double cosW0 = Math.cos(w0);
            double sinW0 = Math.sin(w0);
            double alpha = sinW0 / (2.0 * Q);
            double A = Math.pow(10.0, b.gainDb / 40.0);

            double b0 = 1.0, b1 = 0.0, b2 = 0.0, a0 = 1.0, a1 = 0.0, a2 = 0.0;

            switch (b.type) {
                case 0: // LPF
                    b0 = (1.0 - cosW0) / 2.0;
                    b1 = 1.0 - cosW0;
                    b2 = (1.0 - cosW0) / 2.0;
                    a0 = 1.0 + alpha;
                    a1 = -2.0 * cosW0;
                    a2 = 1.0 - alpha;
                    break;
                case 1: // HPF
                    b0 = (1.0 + cosW0) / 2.0;
                    b1 = -(1.0 + cosW0);
                    b2 = (1.0 + cosW0) / 2.0;
                    a0 = 1.0 + alpha;
                    a1 = -2.0 * cosW0;
                    a2 = 1.0 - alpha;
                    break;
                case 2: // Peak
                    b0 = 1.0 + alpha * A;
                    b1 = -2.0 * cosW0;
                    b2 = 1.0 - alpha * A;
                    a0 = 1.0 + alpha / A;
                    a1 = -2.0 * cosW0;
                    a2 = 1.0 - alpha / A;
                    break;
                case 3: // Notch
                    b0 = 1.0;
                    b1 = -2.0 * cosW0;
                    b2 = 1.0;
                    a0 = 1.0 + alpha;
                    a1 = -2.0 * cosW0;
                    a2 = 1.0 - alpha;
                    break;
            }

            b0 /= a0; b1 /= a0; b2 /= a0; a1 /= a0; a2 /= a0;

            // Frequency response H(e^jw)
            double numReal = b0 + b1 * cosW + b2 * Math.cos(2 * w);
            double numImag = -b1 * sinW - b2 * Math.sin(2 * w);
            double denReal = 1.0 + a1 * cosW + a2 * Math.cos(2 * w);
            double denImag = -a1 * sinW - a2 * Math.sin(2 * w);

            double numMagSq = numReal * numReal + numImag * numImag;
            double denMagSq = denReal * denReal + denImag * denImag;

            if (denMagSq > 0.0) {
                double mag = Math.sqrt(numMagSq / denMagSq);
                double db = 20.0 * Math.log10(Math.max(1e-4, mag));
                totalDb += db;
            }
        }
        return Math.max(MIN_GAIN, Math.min(MAX_GAIN, totalDb));
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        float w = getWidth();
        float h = getHeight();

        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                activeDraggingNode = -1;
                float minDistance = Float.MAX_VALUE;
                for (int b = 0; b < 4; b++) {
                    float nx = freqToX(bands[b].freq, w);
                    float ny = gainToY(bands[b].gainDb, h);
                    float dist = (float) Math.hypot(x - nx, y - ny);
                    if (dist < 60.0f && dist < minDistance) {
                        minDistance = dist;
                        activeDraggingNode = b;
                    }
                }

                if (activeDraggingNode >= 0) {
                    selectedBandIndex = activeDraggingNode;
                    if (listener != null) {
                        listener.onBandSelected(selectedBandIndex);
                    }
                    updateNodeFromTouch(activeDraggingNode, x, y, w, h);
                    return true;
                }
                break;

            case MotionEvent.ACTION_MOVE:
                if (activeDraggingNode >= 0) {
                    updateNodeFromTouch(activeDraggingNode, x, y, w, h);
                    return true;
                }
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                activeDraggingNode = -1;
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void updateNodeFromTouch(int bandIndex, float x, float y, float width, float height) {
        float newFreq = xToFreq(x, width);
        float newGain = yToGain(y, height);

        bands[bandIndex].freq = newFreq;
        bands[bandIndex].gainDb = newGain;

        invalidate();

        if (listener != null) {
            listener.onBandChanged(bandIndex, bands[bandIndex].type, newFreq, newGain, bands[bandIndex].slope);
        }
    }
}
