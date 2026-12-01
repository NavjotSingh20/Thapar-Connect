package com.thaparconnect.backend.cabs;

import java.util.Collections;
import java.util.List;

public interface GeocodingService {

    record Coordinates(double latitude, double longitude) {}

    record LocationSuggestion(String name, double latitude, double longitude) {}

    Coordinates geocode(String locationName);

    Coordinates getCampusDefaultCoordinates();

    default List<LocationSuggestion> suggestLocations(String query, int limit) {
        if (query == null || query.trim().isEmpty()) {
            return Collections.emptyList();
        }
        Coordinates coords = geocode(query);
        return coords != null
                ? List.of(new LocationSuggestion(query.trim(), coords.latitude(), coords.longitude()))
                : Collections.emptyList();
    }
}
