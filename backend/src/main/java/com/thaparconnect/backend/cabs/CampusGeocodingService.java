package com.thaparconnect.backend.cabs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class CampusGeocodingService implements GeocodingService {

    private static final Coordinates THAPAR_CAMPUS = new Coordinates(30.3547, 76.3697);
    private static final String NOMINATIM_BASE_URL = "https://nominatim.openstreetmap.org/search";
    private static final String USER_AGENT = "ThaparConnect-App";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(4);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

    @FunctionalInterface
    interface NominatimHttpFetcher {
        String fetch(String url) throws Exception;
    }

    private final Map<String, LocationSuggestion> exactCampusLocations = new ConcurrentHashMap<>();
    private final Map<String, LocationSuggestion> substringCampusAliases = new LinkedHashMap<>();
    private final Map<String, Coordinates> externalGeocodeCache = new ConcurrentHashMap<>();
    private final Map<String, List<LocationSuggestion>> externalSuggestionCache = new ConcurrentHashMap<>();

    private final ObjectMapper objectMapper;
    private final NominatimHttpFetcher httpFetcher;

    @Autowired
    public CampusGeocodingService() {
        this(
                new ObjectMapper(),
                createDefaultFetcher(HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build())
        );
    }

    CampusGeocodingService(ObjectMapper objectMapper, NominatimHttpFetcher httpFetcher) {
        this.objectMapper = objectMapper;
        this.httpFetcher = httpFetcher;
        initKnownLocations();
    }

    private static NominatimHttpFetcher createDefaultFetcher(HttpClient httpClient) {
        return url -> {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(REQUEST_TIMEOUT)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return response.body();
            }
            log.warn("Nominatim geocoding returned HTTP {} for URL {}", response.statusCode(), url);
            return null;
        };
    }

    private void initKnownLocations() {
        LocationSuggestion thapar = new LocationSuggestion("Thapar University Campus, Patiala", THAPAR_CAMPUS.latitude(), THAPAR_CAMPUS.longitude());
        registerSubstringAlias("thapar university campus, patiala", thapar);
        registerSubstringAlias("thapar institute of engineering & technology", thapar);
        registerSubstringAlias("thapar university", thapar);
        registerSubstringAlias("thapar campus", thapar);
        registerSubstringAlias("thapar", thapar);
        registerSubstringAlias("tiet", thapar);
        exactCampusLocations.put("campus", thapar);

        LocationSuggestion chdAirport = new LocationSuggestion("Chandigarh Airport (IXC)", 30.6735, 76.7885);
        registerSubstringAlias("shaheed bhagat singh international airport", chdAirport);
        registerSubstringAlias("chandigarh international airport", chdAirport);
        registerSubstringAlias("chandigarh airport", chdAirport);
        registerSubstringAlias("ixc", chdAirport);

        LocationSuggestion delAirport = new LocationSuggestion("Delhi IGI Airport (DEL)", 28.5562, 77.1000);
        registerSubstringAlias("indira gandhi international airport", delAirport);
        registerSubstringAlias("delhi airport", delAirport);
        registerSubstringAlias("igi airport", delAirport);
        registerSubstringAlias("delhi t3", delAirport);
        registerSubstringAlias("delhi t1", delAirport);

        LocationSuggestion busStand = new LocationSuggestion("Patiala Bus Stand", 30.3256, 76.4022);
        registerSubstringAlias("patiala bus stand", busStand);
        registerSubstringAlias("prtc bus stand", busStand);
        exactCampusLocations.put("bus stand", busStand);

        LocationSuggestion railwayStation = new LocationSuggestion("Patiala Railway Station", 30.3340, 76.3980);
        registerSubstringAlias("patiala railway station", railwayStation);
        registerSubstringAlias("patiala station", railwayStation);

        LocationSuggestion rajpura = new LocationSuggestion("Rajpura Junction", 30.4840, 76.5938);
        registerSubstringAlias("rajpura junction", rajpura);
        exactCampusLocations.put("rajpura", rajpura);

        LocationSuggestion ambala = new LocationSuggestion("Ambala Cantt", 30.3312, 76.8406);
        registerSubstringAlias("ambala cantt", ambala);
        exactCampusLocations.put("ambala", ambala);
    }

    private void registerSubstringAlias(String key, LocationSuggestion suggestion) {
        exactCampusLocations.put(key, suggestion);
        substringCampusAliases.put(key, suggestion);
    }

    @Override
    public Coordinates geocode(String locationName) {
        if (locationName == null || locationName.trim().isEmpty()) {
            return THAPAR_CAMPUS;
        }

        String trimmed = locationName.trim();
        String normalized = trimmed.toLowerCase(Locale.ROOT);

        LocationSuggestion fastHit = findInLocalCache(normalized);
        if (fastHit != null) {
            return new Coordinates(fastHit.latitude(), fastHit.longitude());
        }

        Coordinates cachedExternal = externalGeocodeCache.get(normalized);
        if (cachedExternal != null) {
            return cachedExternal;
        }

        List<LocationSuggestion> results = queryNominatim(trimmed, 1);
        if (!results.isEmpty()) {
            LocationSuggestion top = results.get(0);
            Coordinates coords = new Coordinates(top.latitude(), top.longitude());
            externalGeocodeCache.put(normalized, coords);
            return coords;
        }

        // Fall back to campus coordinates only if Nominatim fails or returns no results
        return THAPAR_CAMPUS;
    }

    @Override
    public List<LocationSuggestion> suggestLocations(String query, int limit) {
        if (query == null || query.trim().isEmpty()) {
            return Collections.emptyList();
        }

        String trimmed = query.trim();
        String normalized = trimmed.toLowerCase(Locale.ROOT);
        int cappedLimit = Math.min(Math.max(1, limit), 8);

        List<LocationSuggestion> localMatches = findMatchingLocalSuggestions(normalized);
        if (!localMatches.isEmpty() && localMatches.size() >= cappedLimit) {
            return localMatches.subList(0, cappedLimit);
        }

        String cacheKey = normalized + "|" + cappedLimit;
        List<LocationSuggestion> cached = externalSuggestionCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        List<LocationSuggestion> combined = new ArrayList<>(localMatches);
        List<LocationSuggestion> remote = queryNominatim(trimmed, cappedLimit);
        for (LocationSuggestion item : remote) {
            boolean duplicate = combined.stream().anyMatch(
                    existing -> Math.abs(existing.latitude() - item.latitude()) < 0.0005
                            && Math.abs(existing.longitude() - item.longitude()) < 0.0005
            );
            if (!duplicate) {
                combined.add(item);
            }
            if (combined.size() >= cappedLimit) {
                break;
            }
        }

        if (!remote.isEmpty()) {
            Coordinates topCoords = new Coordinates(remote.get(0).latitude(), remote.get(0).longitude());
            externalGeocodeCache.putIfAbsent(normalized, topCoords);
            externalSuggestionCache.put(cacheKey, List.copyOf(combined));
        }

        return combined;
    }

    @Override
    public Coordinates getCampusDefaultCoordinates() {
        return THAPAR_CAMPUS;
    }

    private LocationSuggestion findInLocalCache(String normalized) {
        LocationSuggestion exact = exactCampusLocations.get(normalized);
        if (exact != null) {
            return exact;
        }
        for (Map.Entry<String, LocationSuggestion> entry : substringCampusAliases.entrySet()) {
            if (normalized.contains(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }

    private List<LocationSuggestion> findMatchingLocalSuggestions(String normalized) {
        List<LocationSuggestion> matches = new ArrayList<>();
        for (LocationSuggestion candidate : List.of(
                new LocationSuggestion("Chandigarh Airport (IXC)", 30.6735, 76.7885),
                new LocationSuggestion("Delhi IGI Airport (DEL)", 28.5562, 77.1000),
                new LocationSuggestion("Patiala Railway Station", 30.3340, 76.3980),
                new LocationSuggestion("Patiala Bus Stand", 30.3256, 76.4022),
                new LocationSuggestion("Rajpura Junction", 30.4840, 76.5938),
                new LocationSuggestion("Ambala Cantt", 30.3312, 76.8406),
                new LocationSuggestion("Thapar University Campus, Patiala", THAPAR_CAMPUS.latitude(), THAPAR_CAMPUS.longitude())
        )) {
            if (candidate.name().toLowerCase(Locale.ROOT).contains(normalized)) {
                matches.add(candidate);
            }
        }
        LocationSuggestion exact = exactCampusLocations.get(normalized);
        if (exact != null && matches.stream().noneMatch(m -> m.name().equals(exact.name()))) {
            matches.add(0, exact);
        }
        return matches;
    }

    private List<LocationSuggestion> queryNominatim(String query, int limit) {
        try {
            String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
            String url = NOMINATIM_BASE_URL + "?q=" + encoded + "&format=json&limit=" + limit;
            String body = httpFetcher.fetch(url);
            if (body == null || body.isBlank()) {
                return Collections.emptyList();
            }

            JsonNode root = objectMapper.readTree(body);
            if (!root.isArray() || root.isEmpty()) {
                return Collections.emptyList();
            }

            List<LocationSuggestion> results = new ArrayList<>();
            for (JsonNode node : root) {
                JsonNode latNode = node.get("lat");
                JsonNode lonNode = node.get("lon");
                if (latNode == null || lonNode == null) {
                    continue;
                }
                double lat = Double.parseDouble(latNode.asText());
                double lon = Double.parseDouble(lonNode.asText());
                String displayName = node.hasNonNull("display_name")
                        ? node.get("display_name").asText()
                        : query;
                results.add(new LocationSuggestion(displayName, lat, lon));
            }
            return results;
        } catch (Exception e) {
            log.warn("Nominatim geocoding failed for '{}': {}", query, e.getMessage());
            return Collections.emptyList();
        }
    }
}