package app.neurolingua.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

final class SelfAdministeredLocationDialog {
    private final Activity activity;
    private final Consumer<Map<String, String>> confirmed;
    private final LinearLayout content;
    private final Spinner region;
    private final Spinner district;
    private final Spinner city;
    private final Spinner building;
    private final Spinner floor;
    private final EditText customRegion;
    private final EditText customDistrict;
    private final EditText customCity;
    private final EditText customBuilding;
    private final AlertDialog dialog;
    SelfAdministeredLocationDialog(Activity activity, Map<String, String> saved,
                                   Consumer<Map<String, String>> confirmed) {
        this.activity = activity;
        this.confirmed = confirmed;
        content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        content.setPadding(pad, dp(8), pad, pad);

        region = addSpinner("Country / Region", PhilippineLocations.regions());
        customRegion = addCustomField("Type country / region");
        district = addSpinner("Province / District", PhilippineLocations.districts(""));
        customDistrict = addCustomField("Type province / district");
        city = addSpinner("City / Municipality", PhilippineLocations.cities(""));
        customCity = addCustomField("Type city / municipality");
        building = addSpinner("Building / Place Type", PhilippineLocations.buildingTypes());
        building.setTag("optional-custom");
        customBuilding = addCustomField("Optional building / place name");
        floor = addSpinner("Floor Level", PhilippineLocations.floorLevels());
        customBuilding.setVisibility(View.VISIBLE);

        prefill(region, saved.get("region"), PhilippineLocations.regions(), customRegion);
        refreshDistricts(saved.get("district"), saved.get("city"));
        prefill(building, saved.get("building"), PhilippineLocations.buildingTypes(), customBuilding);
        prefill(floor, saved.get("floor"), PhilippineLocations.floorLevels(), null);
        setCustomVisibility();

        region.setOnItemSelectedListener(new SimpleSelectionListener(region, position -> {
            customDistrict.setText("");
            customCity.setText("");
            refreshDistricts("", "");
            setCustomVisibility();
        }));
        district.setOnItemSelectedListener(new SimpleSelectionListener(district, position -> {
            customCity.setText("");
            refreshCities("");
            setCustomVisibility();
        }));
        city.setOnItemSelectedListener(new SimpleSelectionListener(city, position -> setCustomVisibility()));
        building.setOnItemSelectedListener(new SimpleSelectionListener(building, position -> setCustomVisibility()));

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(false);
        scroll.addView(content);
        dialog = new AlertDialog.Builder(activity)
                .setTitle("Confirm Your Current Location")
                .setMessage("Confirm these details before your self-administered assessment. They are used only as local scoring references.")
                .setView(scroll)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Start assessment", null)
                .create();
    }

    void show() {
        dialog.setOnShowListener(ignored -> {
            if (activity instanceof MainActivity main && main.customUi != null) {
                main.customUi.dialog(dialog, content);
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> confirm());
        });
        dialog.show();
    }

    private void confirm() {
        Map<String, String> values = new HashMap<>();
        values.put("region", selectedValue(region, customRegion));
        values.put("district", selectedValue(district, customDistrict));
        values.put("city", selectedValue(city, customCity));
        values.put("building", selectedValue(building, customBuilding));
        values.put("floor", floor.getSelectedItemPosition() > 0 ? text(floor) : "");
        for (String required : List.of("region", "district", "city", "building", "floor")) {
            if (values.get(required).isBlank()
                    || values.get(required).equals("Philippines")
                    || values.get(required).equals("Province / district not listed")
                    || values.get(required).equals("City / municipality not listed")) {
                Spinner field = switch (required) {
                    case "region" -> region;
                    case "district" -> district;
                    case "city" -> city;
                    case "floor" -> floor;
                    default -> building;
                };
                EditText custom = "floor".equals(required) ? null : editFor(required);
                if (custom != null && custom.isShown() && PhilippineLocations.OTHER.equals(text(field))) {
                    custom.requestFocus();
                    custom.setError("Enter this location detail.");
                } else {
                    field.requestRectangleOnScreen(new android.graphics.Rect(0, 0, field.getWidth(), field.getHeight()));
                    field.performClick();
                }
                return;
            }
        }
        confirmed.accept(values);
        dialog.dismiss();
    }

    private EditText editFor(String key) {
        return switch (key) {
            case "region" -> customRegion;
            case "district" -> customDistrict;
            case "city" -> customCity;
            default -> customBuilding;
        };
    }

    private void refreshDistricts(String districtValue, String cityValue) {
        List<String> options = PhilippineLocations.districts(text(region));
        setItems(district, options, null);
        prefill(district, districtValue, options, customDistrict);
        refreshCities(cityValue);
    }

    private void refreshCities(String cityValue) {
        List<String> options = PhilippineLocations.cities(text(district));
        setItems(city, options, null);
        prefill(city, cityValue, options, customCity);
    }

    private Spinner addSpinner(String label, List<String> options) {
        TextView title = new TextView(activity);
        title.setText(label);
        title.setTextSize(17);
        title.setTextColor(ThemeColors.get(activity, R.attr.paletteText));
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.topMargin = dp(10);
        content.addView(title, titleParams);
        Spinner spinner = new Spinner(activity);
        title.setLabelFor(View.generateViewId());
        spinner.setId(title.getLabelFor());
        spinner.setMinimumHeight(dp(56));
        spinner.setBackground(ThemeColors.background(activity, R.drawable.button_outline));
        spinner.setPadding(dp(8), 0, dp(8), 0);
        setItems(spinner, options, null);
        content.addView(spinner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return spinner;
    }

    private EditText addCustomField(String hint) {
        EditText field = new EditText(activity);
        ThemeColors.styleInput(field);
        field.setHint(hint);
        field.setTextSize(18);
        field.setMinHeight(dp(56));
        field.setVisibility(View.GONE);
        content.addView(field, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return field;
    }

    private void prefill(Spinner spinner, String value, List<String> options, EditText custom) {
        if (value == null || value.isBlank()) return;
        List<String> values = new ArrayList<>(options);
        int index = values.indexOf(value);
        if (index < 0 && !options.contains(PhilippineLocations.OTHER)) {
            values.add(value);
            index = values.size() - 1;
        } else if (index < 0) {
            custom.setText(value);
            index = values.indexOf(PhilippineLocations.OTHER);
        }
        setItems(spinner, values, null);
        spinner.setSelection(index + 1);
    }

    private void setItems(Spinner spinner, List<String> choices, String selected) {
        List<String> values = new ArrayList<>();
        values.add("Select an option");
        values.addAll(choices);
        SeniorSpinnerAdapter adapter = new SeniorSpinnerAdapter(activity, values,
                ThemeColors.get(activity, R.attr.paletteText));
        spinner.setAdapter(adapter);
        if (selected != null && !selected.isBlank()) {
            int position = values.indexOf(selected);
            if (position < 0) {
                if (values.contains(PhilippineLocations.OTHER)) position = values.indexOf(PhilippineLocations.OTHER);
                else {
                    values.add(selected);
                    adapter.notifyDataSetChanged();
                    position = values.indexOf(selected);
                }
            }
            spinner.setSelection(position);
        }
    }

    private void setCustomVisibility() {
        toggleCustom(region, customRegion);
        toggleCustom(district, customDistrict);
        toggleCustom(city, customCity);
        toggleCustom(building, customBuilding);
    }

    private static void toggleCustom(Spinner spinner, EditText field) {
        if (field == null) return;
        String selection = text(spinner);
        boolean custom = PhilippineLocations.OTHER.equals(selection);
        if (spinner.getTag() != null && spinner.getTag().equals("optional-custom")) return;
        field.setVisibility(custom ? View.VISIBLE : View.GONE);
    }

    private String selectedValue(Spinner spinner, EditText custom) {
        String value = text(spinner);
        if (PhilippineLocations.OTHER.equals(value)) return custom.getText().toString().trim();
        if (value.equals("Select an option")) return "";
        if (spinner == building && !custom.getText().toString().trim().isEmpty()) {
            return value + " - " + custom.getText().toString().trim();
        }
        return value;
    }

    private static String text(Spinner spinner) {
        Object selected = spinner.getSelectedItem();
        return selected == null ? "" : selected.toString();
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private final class SimpleSelectionListener implements android.widget.AdapterView.OnItemSelectedListener {
        private final Spinner owner;
        private final java.util.function.IntConsumer selected;
        private String initialValue;
        private boolean first = true;
        SimpleSelectionListener(Spinner owner, java.util.function.IntConsumer selected) {
            this.owner = owner;
            this.selected = selected;
            this.initialValue = text(owner);
        }
        @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
            String value = text(owner);
            if (first && value.equals(initialValue)) {
                first = false;
                return;
            }
            first = false;
            selected.accept(position);
        }
        @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
    }
}
