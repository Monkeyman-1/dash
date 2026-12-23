package uk.tinker.dash;

import android.content.Context;
import android.view.SurfaceView;

/** The camera picture, kept at its own 4:3 shape instead of stretched to fill the screen. */
final class Preview extends SurfaceView {
    Preview(Context c) { super(c); }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        if (w > h) setMeasuredDimension(Math.min(w, h * 4 / 3), Math.min(h, w * 3 / 4));
        else setMeasuredDimension(Math.min(w, h * 3 / 4), Math.min(h, w * 4 / 3));
    }
}
