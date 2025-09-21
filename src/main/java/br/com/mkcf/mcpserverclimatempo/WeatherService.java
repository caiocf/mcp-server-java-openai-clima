package br.com.mkcf.mcpserverclimatempo;

/*
 * Copyright 2024 - 2024
 * Licensed under the Apache License, Version 2.0
 * https://www.apache.org/licenses/LICENSE-2.0
 */

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Service
public class WeatherService {
    private Logger logger = LoggerFactory.getLogger(WeatherService.class);
    // API do NOAA/NWS (cobertura EUA)
    private static final String BASE_URL = "https://api.weather.gov";

    private final RestClient restClient;

    public WeatherService() {
        this.restClient = RestClient.builder()
                .baseUrl(BASE_URL)
                .defaultHeader("Accept", "application/geo+json")
                .defaultHeader("User-Agent", "WeatherApiClient/1.0 (contato@exemplo.com)")
                .build();
    }

    /* ======================= MODELOS ======================= */

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Points(@JsonProperty("properties") Props properties) {
        @JsonIgnoreProperties(ignoreUnknown = true)
        public record Props(@JsonProperty("forecast") String forecast) {}
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Forecast(@JsonProperty("properties") Props properties) {
        @JsonIgnoreProperties(ignoreUnknown = true)
        public record Props(@JsonProperty("periods") List<Period> periods) {}
        @JsonIgnoreProperties(ignoreUnknown = true)
        public record Period(
                @JsonProperty("number") Integer number,
                @JsonProperty("name") String name,
                @JsonProperty("startTime") String startTime,
                @JsonProperty("endTime") String endTime,
                @JsonProperty("isDaytime") Boolean isDayTime,
                @JsonProperty("temperature") Integer temperature,
                @JsonProperty("temperatureUnit") String temperatureUnit,
                @JsonProperty("temperatureTrend") String temperatureTrend,
                @JsonProperty("probabilityOfPrecipitation") Map<String, Object> probabilityOfPrecipitation,
                @JsonProperty("windSpeed") String windSpeed,
                @JsonProperty("windDirection") String windDirection,
                @JsonProperty("icon") String icon,
                @JsonProperty("shortForecast") String shortForecast,
                @JsonProperty("detailedForecast") String detailedForecast
        ) {}
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Alert(@JsonProperty("features") List<Feature> features) {
        @JsonIgnoreProperties(ignoreUnknown = true)
        public record Feature(@JsonProperty("properties") Properties properties) {}
        @JsonIgnoreProperties(ignoreUnknown = true)
        public record Properties(
                @JsonProperty("event") String event,
                @JsonProperty("areaDesc") String areaDesc,
                @JsonProperty("severity") String severity,
                @JsonProperty("description") String description,
                @JsonProperty("instruction") String instruction
        ) {}
    }

    // Estruturas simples para as tools "search" e "fetch"
    public static record SearchResult(String id, String title, String snippet) {}
    public static record SearchResponse(List<SearchResult> results) {}

    /* ======================= TOOLS ======================= */

    /**
     * Obtém a previsão do tempo para uma latitude/longitude específica (EUA).
     * @param latitude  Latitude em graus decimais
     * @param longitude Longitude em graus decimais
     * @return Texto legível com a previsão
     */
    @Tool(description = "Obter previsão do tempo para uma latitude/longitude específica (fonte: weather.gov/NOAA).")
    public String getWeatherForecastByLocation(
            @ToolParam(description = "Latitude em graus decimais") double latitude,
            @ToolParam(description = "Longitude em graus decimais") double longitude) {

        try {
            var points = restClient.get()
                    .uri("/points/{latitude},{longitude}", latitude, longitude)
                    .retrieve()
                    .body(Points.class);

            if (points == null || points.properties() == null || points.properties().forecast() == null) {
                return "Não foi possível localizar a URL de previsão para as coordenadas informadas.";
            }

            var forecast = restClient.get()
                    .uri(points.properties().forecast())
                    .retrieve()
                    .body(Forecast.class);

            if (forecast == null || forecast.properties() == null || forecast.properties().periods() == null) {
                return "Sem dados de previsão para as coordenadas informadas.";
            }

            String forecastText = forecast.properties().periods().stream()
                    .map(p -> {
                        String pop = "";
                        if (p.probabilityOfPrecipitation() != null) {
                            Object v = p.probabilityOfPrecipitation().get("value");
                            if (v instanceof Number n) {
                                pop = " | Prob. precipitação: " + n.intValue() + "%";
                            }
                        }
                        return String.format("""
                                %s:
                                Temperatura: %s %s
                                Vento: %s %s%s
                                Condição: %s

                                """,
                                safe(p.name()),
                                safe(p.temperature()), safe(p.temperatureUnit()),
                                safe(p.windSpeed()), safe(p.windDirection()),
                                pop,
                                safe(p.detailedForecast()));
                    })
                    .collect(Collectors.joining());

            return forecastText.isBlank() ? "Sem dados de previsão." : forecastText;

        } catch (RestClientException ex) {
            return "Falha ao consultar a previsão: " + ex.getMessage();
        }
    }

    /**
     * Obtém alertas meteorológicos para um estado dos EUA (UF de 2 letras, ex.: CA, NY).
     * @param state UF de 2 letras (EUA)
     * @return Texto legível com alertas ativos
     */
    @Tool(description = "Obter alertas meteorológicos por estado dos EUA (UF de 2 letras, ex.: CA, NY).")
    public String getAlerts(
            @ToolParam(description = "UF dos EUA com 2 letras (ex.: CA, NY)") String state) {
        if (state == null || state.isBlank() || state.trim().length() != 2) {
            return "Informe a UF dos EUA com 2 letras (ex.: CA, NY).";
        }
        try {
            String uf = state.trim().toUpperCase();
            Alert alert = restClient.get()
                    .uri("/alerts/active/area/{state}", uf)
                    .retrieve()
                    .body(Alert.class);

            if (alert == null || alert.features() == null || alert.features().isEmpty()) {
                return "Nenhum alerta ativo para " + uf + ".";
            }

            return alert.features()
                    .stream()
                    .map(f -> String.format("""
                            Evento: %s
                            Área: %s
                            Severidade: %s
                            Descrição: %s
                            Instruções: %s

                            """,
                            safe(f.properties().event()),
                            safe(f.properties().areaDesc()),
                            safe(f.properties().severity()),
                            safe(f.properties().description()),
                            safe(f.properties().instruction())))
                    .collect(Collectors.joining("\n"));

        } catch (RestClientException ex) {
            return "Falha ao consultar alertas: " + ex.getMessage();
        }
    }

    /**
     * Tool exigida pelo ChatGPT MCP: busca itens que depois serão consumidos pelo 'fetch'.
     * Exemplos de consulta: "previsao -23.55,-46.63" ou "alertas CA".
     */
    @Tool(description = "Pesquisar o que posso fazer. Exemplos: 'previsao -23.55,-46.63' (forecast) ou 'alertas CA' (alerts). Retorna IDs para usar em 'fetch'.")
    public SearchResponse search(
            @ToolParam(description = "Texto de busca: use 'lat,lon' para previsão ou 'UF' para alertas (EUA).") String query) {

        String q = query == null ? "" : query.trim();
        var results = new ArrayList<SearchResult>();

        // Tenta extrair lat/lon (formatos 'lat,lon' ou 'lat lon')
        String coords = q.replace(',', ' ').replaceAll("\\s+", " ").trim();
        String[] parts = coords.split(" ");
        if (parts.length == 2 && isNumber(parts[0]) && isNumber(parts[1])) {
            double lat = Double.parseDouble(parts[0]);
            double lon = Double.parseDouble(parts[1]);
            results.add(new SearchResult(
                    "forecast:%s,%s".formatted(lat, lon),
                    "Previsão por coordenadas",
                    "Use fetch com id 'forecast:%s,%s'".formatted(lat, lon)
            ));
        }

        // Tenta extrair UF de 2 letras para alertas (EUA)
        String uf = q.toUpperCase().replaceAll("[^A-Z]", "");
        if (uf.length() == 2) {
            results.add(new SearchResult(
                    "alerts:%s".formatted(uf),
                    "Alertas meteorológicos para %s".formatted(uf),
                    "Use fetch com id 'alerts:%s'".formatted(uf)
            ));
        }

        if (results.isEmpty()) {
            results.add(new SearchResult(
                    "help",
                    "Como usar",
                    "Ex.: 'previsao -23.55,-46.63' para previsão; 'alertas CA' para alertas (EUA)."
            ));
        }
        return new SearchResponse(results);
    }

    /**
     * Tool exigida pelo ChatGPT MCP: consome o ID retornado por 'search'.
     * Suporta: 'forecast:lat,lon', 'alerts:UF' e 'help'.
     */
    @Tool(description = "Resgatar um item retornado por 'search' (IDs: 'forecast:lat,lon', 'alerts:UF', 'help').")
    public String fetch(@ToolParam(description = "ID retornado pelo 'search'") String id) {


        if (id == null || id.isBlank()) return "ID vazio.";
        try {
            if (id.startsWith("forecast:")) {
                var coords = id.substring("forecast:".length()).split(",");
                if (coords.length != 2) return "ID inválido p/ forecast. Esperado: 'forecast:lat,lon'.";
                double lat = Double.parseDouble(coords[0]);
                double lon = Double.parseDouble(coords[1]);
                return getWeatherForecastByLocation(lat, lon);
            }
            if (id.startsWith("alerts:")) {
                var uf = id.substring("alerts:".length()).trim();
                if (uf.length() != 2) return "ID inválido p/ alerts. Esperado: 'alerts:UF'.";
                return getAlerts(uf);
            }
            if ("help".equalsIgnoreCase(id)) {
                return """
                        Exemplos:
                        - search: "previsao -23.55,-46.63"  → fetch id "forecast:-23.55,-46.63"
                        - search: "alertas CA"              → fetch id "alerts:CA"
                        """;
            }
            return "ID não reconhecido: " + id;
        } catch (Exception e) {
            return "Falha no fetch para '%s': %s".formatted(id, e.getMessage());
        }
    }



    /* ======================= HELPERS ======================= */

    private static boolean isNumber(String s) {
        try { Double.parseDouble(s); return true; } catch (Exception e) { return false; }
    }

    private static String safe(Object o) {
        return o == null ? "-" : o.toString();
    }

    /* ======================= MAIN (teste local) ======================= */

    public static void main(String[] args) {
        WeatherService client = new WeatherService();
        System.out.println(client.getWeatherForecastByLocation(47.6062, -122.3321));
        System.out.println(client.getAlerts("NY"));
        System.out.println(client.search("-23.55,-46.63"));
        System.out.println(client.fetch("forecast:-23.55,-46.63"));
    }
}
