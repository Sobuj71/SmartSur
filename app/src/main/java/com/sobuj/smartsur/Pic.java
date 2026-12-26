package com.sobuj.smartsur;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

/** মাপ আগে থেকেই ঠিক করা ছবি: নতুন ছবি বসলে পুরো সারি আবার মাপা হয় না, তাই তালিকা হালকা চলে। */
final class Pic extends ImageView {
    private boolean quiet = false;

    Pic(Context c) {
        super(c);
        setScaleType(ScaleType.CENTER_CROP);
    }

    @Override
    public void setImageDrawable(Drawable d) {
        quiet = true;
        super.setImageDrawable(d);
        quiet = false;
    }

    @Override
    public void requestLayout() { if (!quiet) super.requestLayout(); }
}
