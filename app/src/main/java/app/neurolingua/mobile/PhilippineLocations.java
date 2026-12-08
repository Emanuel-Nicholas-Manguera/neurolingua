package app.neurolingua.mobile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class PhilippineLocations {
    static final String OTHER = "Other (Type manually)";
    static final String CUSTOM = "Custom";

    private static final List<String> REGIONS = List.of(
            "Philippines",
            "National Capital Region (NCR)",
            "Cordillera Administrative Region (CAR)",
            "Region I (Ilocos Region)",
            "Region II (Cagayan Valley)",
            "Region III (Central Luzon)",
            "Region IV-A (CALABARZON)",
            "MIMAROPA Region",
            "Region V (Bicol Region)",
            "Region VI (Western Visayas)",
            "Region VII (Central Visayas)",
            "Region VIII (Eastern Visayas)",
            "Region IX (Zamboanga Peninsula)",
            "Region X (Northern Mindanao)",
            "Region XI (Davao Region)",
            "Region XII (SOCCSKSARGEN)",
            "Region XIII (Caraga)",
            "Bangsamoro Autonomous Region in Muslim Mindanao (BARMM)",
            OTHER);

    private static final Map<String, List<String>> DISTRICTS = new LinkedHashMap<>();
    private static final Map<String, List<String>> CITIES = new LinkedHashMap<>();

    static {
        DISTRICTS.put(REGIONS.get(1), List.of(
                "Metro Manila - First District (Manila)",
                "Second District (Mandaluyong / Marikina / Pasig / Quezon City / San Juan)",
                "Third District (Caloocan / Malabon / Navotas / Valenzuela)",
                "Fourth District (Las Piñas / Makati / Muntinlupa / Parañaque / Pasay / Pateros / Taguig)"));
        DISTRICTS.put(REGIONS.get(6), List.of("Cavite", "Laguna", "Batangas", "Rizal", "Quezon"));
        DISTRICTS.put(REGIONS.get(5), List.of(
                "Aurora", "Bataan", "Bulacan", "Nueva Ecija", "Pampanga", "Tarlac", "Zambales"));
        DISTRICTS.put(REGIONS.get(10), List.of(
                "Bohol", "Cebu", "Negros Oriental", "Siquijor"));

        CITIES.put("Metro Manila - First District (Manila)", List.of("Manila"));
        CITIES.put("Second District (Mandaluyong / Marikina / Pasig / Quezon City / San Juan)",
                List.of("Mandaluyong", "Marikina", "Pasig", "Quezon City", "San Juan"));
        CITIES.put("Third District (Caloocan / Malabon / Navotas / Valenzuela)",
                List.of("Caloocan", "Malabon", "Navotas", "Valenzuela"));
        CITIES.put("Fourth District (Las Piñas / Makati / Muntinlupa / Parañaque / Pasay / Pateros / Taguig)",
                List.of("Las Piñas", "Makati", "Muntinlupa", "Parañaque", "Pasay", "Pateros", "Taguig"));
        CITIES.put("Cavite", List.of("Bacoor", "Cavite City", "Dasmariñas", "General Trias", "Tagaytay"));
        CITIES.put("Laguna", List.of("Biñan", "Calamba", "San Pablo", "Santa Rosa"));
        CITIES.put("Batangas", List.of("Batangas City", "Lipa", "Tanauan"));
        CITIES.put("Rizal", List.of("Antipolo", "Taytay", "Cainta"));
        CITIES.put("Quezon", List.of("Lucena", "Tayabas"));
        CITIES.put("Cebu", List.of("Cebu City", "Lapu-Lapu", "Mandaue", "Talisay"));
        CITIES.put("Bohol", List.of("Tagbilaran"));
        CITIES.put("Negros Oriental", List.of("Dumaguete"));
        CITIES.put("Siquijor", List.of("Siquijor"));
    }

    static List<String> regions() {
        return REGIONS;
    }

    static List<String> districts(String region) {
        List<String> known = DISTRICTS.get(region);
        if (known != null) return withOther(known);
        return List.of("Province / district not listed", OTHER);
    }

    static List<String> cities(String district) {
        List<String> known = CITIES.get(district);
        if (known != null) return withOther(known);
        return List.of("City / municipality not listed", OTHER);
    }

    static List<String> buildingTypes() {
        return List.of("Home / Residence", "Hospital / Clinic", "Barangay Health Center",
                "School / University", "Office", OTHER);
    }

    static List<String> floorLevels() {
        return List.of("1st Floor / Ground Floor", "2nd Floor", "3rd Floor",
                "4th Floor", "5th Floor or higher", "Basement");
    }

    static List<String> withOther(List<String> values) {
        List<String> result = new ArrayList<>(values);
        result.add(OTHER);
        return result;
    }

    private PhilippineLocations() { }
}
