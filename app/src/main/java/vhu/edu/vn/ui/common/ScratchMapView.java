package vhu.edu.vn.ui.common;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import vhu.edu.vn.utils.Constants;

/**
 * Interactive Canvas view allowing receptionists to draw/mark scratches,
 * cracks, or dents on a schematic of the device (front and back).
 */
public class ScratchMapView extends View {
    private static final class Stroke {
        final Path path = new Path();
        final boolean isTap;
        final float tapX;
        final float tapY;

        Stroke(float x, float y) {
            this.tapX = x;
            this.tapY = y;
            this.isTap = true;
            this.path.moveTo(x, y);
        }

        Stroke(Path path) {
            this.path.set(path);
            this.isTap = false;
            this.tapX = 0f;
            this.tapY = 0f;
        }
    }

    private final List<Stroke> strokes = new ArrayList<>();
    private Path currentPath;
    private float downX;
    private float downY;
    private boolean moved;
    private String deviceType = Constants.DEVICE_TYPE_PHONE;

    private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint detailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint markPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tapFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public ScratchMapView(Context context) {
        super(context);
        init();
    }

    public ScratchMapView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ScratchMapView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        float density = getResources().getDisplayMetrics().density;

        outlinePaint.setStyle(Paint.Style.STROKE);
        outlinePaint.setStrokeWidth(2f * density);
        outlinePaint.setColor(Color.parseColor("#64748B"));

        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(Color.parseColor("#F8FAFC"));

        detailPaint.setStyle(Paint.Style.STROKE);
        detailPaint.setStrokeWidth(1.2f * density);
        detailPaint.setColor(Color.parseColor("#94A3B8"));

        labelPaint.setColor(Color.parseColor("#475569"));
        labelPaint.setTextSize(11f * density);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setFakeBoldText(true);

        markPaint.setStyle(Paint.Style.STROKE);
        markPaint.setStrokeCap(Paint.Cap.ROUND);
        markPaint.setStrokeJoin(Paint.Join.ROUND);
        markPaint.setStrokeWidth(3.2f * density);
        markPaint.setColor(Color.parseColor("#DC2626"));

        tapFillPaint.setStyle(Paint.Style.FILL);
        tapFillPaint.setColor(Color.parseColor("#33DC2626"));
    }

    public void setDeviceType(String deviceType) {
        this.deviceType = deviceType != null ? deviceType : Constants.DEVICE_TYPE_PHONE;
        invalidate();
    }

    public boolean hasMarkings() {
        return !strokes.isEmpty();
    }

    public void undo() {
        if (!strokes.isEmpty()) {
            strokes.remove(strokes.size() - 1);
            invalidate();
        }
    }

    public void clear() {
        strokes.clear();
        currentPath = null;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(Color.WHITE);

        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float density = getResources().getDisplayMetrics().density;
        float pad = 12f * density;
        float labelSpace = 18f * density;
        float availW = (w - pad * 3f) / 2f;
        float availH = h - pad * 2f - labelSpace;

        if (Constants.DEVICE_TYPE_LAPTOP.equals(deviceType)) {
            drawDeviceOutline(canvas, pad, pad, availW, availH, true, "Mặt trên / Màn hình");
            drawDeviceOutline(canvas, pad * 2f + availW, pad, availW, availH, false, "Mặt đáy / Bàn phím");
        } else {
            float aspect = Constants.DEVICE_TYPE_TABLET.equals(deviceType) ? 0.72f : 0.52f;
            float boxW = Math.min(availW, availH * aspect);
            float boxH = boxW / aspect;
            float top = pad + (availH - boxH) / 2f;
            float left1 = pad + (availW - boxW) / 2f;
            float left2 = pad * 2f + availW + (availW - boxW) / 2f;

            drawDeviceOutline(canvas, left1, top, boxW, boxH, true, "Mặt trước");
            drawDeviceOutline(canvas, left2, top, boxW, boxH, false, "Mặt sau");
        }

        float tapRadius = 9f * density;
        for (Stroke stroke : strokes) {
            if (stroke.isTap) {
                canvas.drawCircle(stroke.tapX, stroke.tapY, tapRadius, tapFillPaint);
                canvas.drawCircle(stroke.tapX, stroke.tapY, tapRadius, markPaint);
                float d = tapRadius * 0.45f;
                canvas.drawLine(stroke.tapX - d, stroke.tapY - d, stroke.tapX + d, stroke.tapY + d, markPaint);
                canvas.drawLine(stroke.tapX - d, stroke.tapY + d, stroke.tapX + d, stroke.tapY - d, markPaint);
            } else {
                canvas.drawPath(stroke.path, markPaint);
            }
        }
        if (currentPath != null) {
            canvas.drawPath(currentPath, markPaint);
        }
    }

    private void drawDeviceOutline(Canvas canvas, float left, float top, float width, float height, boolean isFront, String label) {
        float density = getResources().getDisplayMetrics().density;
        float radius = 12f * density;
        RectF body = new RectF(left, top, left + width, top + height);
        canvas.drawRoundRect(body, radius, radius, fillPaint);
        canvas.drawRoundRect(body, radius, radius, outlinePaint);

        if (isFront) {
            float inset = 6f * density;
            RectF screen = new RectF(left + inset, top + inset * 1.6f, left + width - inset, top + height - inset * 1.6f);
            canvas.drawRoundRect(screen, 6f * density, 6f * density, detailPaint);
            canvas.drawCircle(left + width / 2f, top + inset * 0.9f, 2f * density, detailPaint);
        } else {
            float camW = width * 0.28f;
            float camH = camW;
            RectF camera = new RectF(left + 8f * density, top + 8f * density, left + 8f * density + camW, top + 8f * density + camH);
            canvas.drawRoundRect(camera, 6f * density, 6f * density, detailPaint);
        }

        canvas.drawText(label, left + width / 2f, top + height + 14f * density, labelPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        float touchSlop = 8f * getResources().getDisplayMetrics().density;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                downX = x;
                downY = y;
                moved = false;
                currentPath = new Path();
                currentPath.moveTo(x, y);
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (currentPath != null) {
                    if (Math.hypot(x - downX, y - downY) > touchSlop) {
                        moved = true;
                    }
                    currentPath.lineTo(x, y);
                    invalidate();
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (currentPath != null) {
                    if (moved) {
                        strokes.add(new Stroke(currentPath));
                    } else {
                        strokes.add(new Stroke(downX, downY));
                    }
                    currentPath = null;
                    invalidate();
                }
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                return true;
        }
        return super.onTouchEvent(event);
    }

    @Nullable
    public String exportToPngFile(Context context, String prefix) {
        if (getWidth() <= 0 || getHeight() <= 0) return null;
        try {
            Bitmap bitmap = Bitmap.createBitmap(getWidth(), getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            draw(canvas);

            File dir = new File(context.getFilesDir(), "damage_maps");
            if (!dir.exists() && !dir.mkdirs()) {
                return null;
            }
            String safePrefix = (prefix != null && !prefix.trim().isEmpty())
                    ? prefix.trim().replaceAll("[^A-Za-z0-9_-]", "_")
                    : "device";
            File outFile = new File(dir, safePrefix + "_" + System.currentTimeMillis() + ".png");
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos);
                fos.flush();
            }
            bitmap.recycle();
            return outFile.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }
}
