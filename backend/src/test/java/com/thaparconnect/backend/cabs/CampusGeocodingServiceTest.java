package com.thaparconnect.backend.cabs;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class CampusGeocodingServiceTest {

    @Test
    void geocode_knownCampusHub_usesFastCacheWithoutRemoteCall() {
        AtomicInteger remoteCalls = new AtomicInteger(0);
        CampusGeocodingService service = new CampusGeocodingService(new ObjectMapper(), url -> {
            remoteCalls.incrementAndGet();
            return "[]";
        });

        GeocodingService.Coordinates coords = service.geocode("Chandigarh Airport");
        assertEquals(30.6735, coords.latitude(), 0.0001);
        assertEquals(76.7885, coords.longitude(), 0.0001);
        assertEquals(0, remoteCalls.get());
    }

    @Test
    void geocode_customLocation_queriesNominatimAndCachesResult() {
        AtomicInteger remoteCalls = new AtomicInteger(0);
        CampusGeocodingService service = new CampusGeocodingService(new ObjectMapper(), url -> {
            remoteCalls.incrementAndGet();
            assertTrue(url.contains("nominatim.openstreetmap.org/search"));
            assertTrue(url.contains("Ardee"));
            assertTrue(url.contains("format=json"));
            return """
                    [
                      {
                        "display_name": "Ardee Mall, Sector 52, Gurugram, Haryana, India",
                        "lat": "28.43215",
                        "lon": "77.08123"
                      }
                    ]
                    """;
        });

        GeocodingService.Coordinates first = service.geocode("Ardee Mall, Gurgaon");
        assertEquals(28.43215, first.latitude(), 0.0001);
        assertEquals(77.08123, first.longitude(), 0.0001);
        assertEquals(1, remoteCalls.get());

        // Second lookup hits external cache
        GeocodingService.Coordinates second = service.geocode("  ardee mall, gurgaon  ");
        assertEquals(28.43215, second.latitude(), 0.0001);
        assertEquals(77.08123, second.longitude(), 0.0001);
        assertEquals(1, remoteCalls.get());
    }

    @Test
    void geocode_cityBusStand_doesNotFalselyMatchPatialaBusStand() {
        AtomicInteger remoteCalls = new AtomicInteger(0);
        CampusGeocodingService service = new CampusGeocodingService(new ObjectMapper(), url -> {
            remoteCalls.incrementAndGet();
            return """
                    [{"display_name": "ISBT Sector 43, Chandigarh", "lat": "30.7180", "lon": "76.7432"}]
                    """;
        });

        GeocodingService.Coordinates coords = service.geocode("Sector 43 Bus Stand, Chandigarh");
        assertEquals(30.7180, coords.latitude(), 0.0001);
        assertEquals(76.7432, coords.longitude(), 0.0001);
        assertEquals(1, remoteCalls.get());
    }

    @Test
    void geocode_nominatimFailure_fallsBackToCampusDefault() {
        CampusGeocodingService service = new CampusGeocodingService(new ObjectMapper(), url -> {
            throw new RuntimeException("Network timeout");
        });

        GeocodingService.Coordinates coords = service.geocode("Some Unreachable Place");
        assertEquals(30.3547, coords.latitude(), 0.0001);
        assertEquals(76.3697, coords.longitude(), 0.0001);
    }

    @Test
    void suggestLocations_returnsCombinedSuggestions() {
        CampusGeocodingService service = new CampusGeocodingService(new ObjectMapper(), url -> """
                [
                  {"display_name": "Elante Mall, Industrial Area Phase I, Chandigarh", "lat": "30.7055", "lon": "76.8013"}
                ]
                """);

        List<GeocodingService.LocationSuggestion> suggestions = service.suggestLocations("Elante Mall Chandigarh", 5);
        assertEquals(1, suggestions.size());
        assertTrue(suggestions.get(0).name().contains("Elante Mall"));
        assertEquals(30.7055, suggestions.get(0).latitude(), 0.0001);
    }
}