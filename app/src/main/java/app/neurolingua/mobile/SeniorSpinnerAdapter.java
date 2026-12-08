package app.neurolingua.mobile;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import java.util.List;

final class SeniorSpinnerAdapter extends ArrayAdapter<String> {
    private final Context context;
    private final int textColor;

    SeniorSpinnerAdapter(Context context, List<String> values, int textColor) {
        super(context, android.R.layout.simple_spinner_item, values);
        this.context = context;
        this.textColor = textColor;
        setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
    }

    @Override public View getView(int position, View convertView, ViewGroup parent) {
        return style(super.getView(position, convertView, parent));
    }

    @Override public View getDropDownView(int position, View convertView, ViewGroup parent) {
        return style(super.getDropDownView(position, convertView, parent));
    }

    private View style(View view) {
        if (view instanceof TextView text) {
            text.setTextSize(17);
            text.setMinHeight(Math.round(56 * context.getResources().getDisplayMetrics().density));
            text.setTextColor(textColor);
            text.setGravity(android.view.Gravity.CENTER_VERTICAL);
            text.setPadding(Math.round(12 * context.getResources().getDisplayMetrics().density),
                    text.getPaddingTop(), text.getPaddingRight(), text.getPaddingBottom());
        }
        return view;
    }
}
