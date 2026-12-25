package com.reportcalendar.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.*;
import android.view.View;
import android.widget.EditText;

/** Shared keyboard focus and press feedback for programmatically built screens. */
final class PlannerUi {
    private PlannerUi() {}

    static void feedback(View target) {
        Drawable background = target.getBackground();
        if (background != null && !(background instanceof RippleDrawable))
            target.setBackground(new RippleDrawable(ColorStateList.valueOf(0x266E65DF), background, null));
    }

    static void field(EditText input, int fill) {
        Context c = input.getContext();
        float density = c.getResources().getDisplayMetrics().density;
        StateListDrawable states = new StateListDrawable();
        for (boolean focus : new boolean[]{true,false}) {
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(c.getColor(focus ? R.color.surface_primary : fill));
            shape.setCornerRadius(14 * density);
            shape.setStroke(Math.round(density * (focus ? 2 : 1)), c.getColor(focus ? R.color.planner_accent : R.color.outline));
            states.addState(focus ? new int[]{android.R.attr.state_focused} : new int[0], shape);
        }
        input.setBackground(states);
        input.setTextColor(c.getColor(R.color.text_primary));
        input.setHintTextColor(c.getColor(R.color.text_secondary));
    }
}
