package me.arnavpmr.lvc.core.git.auth;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

public final class LvcGitHubDeviceFlow
{
    public static final String GRANT_TYPE = "urn:ietf:params:oauth:grant-type:device_code";
    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final int SLOW_DOWN_EXTRA_SECONDS = 5;

    private final HttpClient client;
    private final String clientId;
    private final URI loginBase;
    private final URI apiBase;

    public LvcGitHubDeviceFlow(String clientId)
    {
        this(clientId, URI.create("https://github.com/"), URI.create("https://api.github.com/"));
    }

    public LvcGitHubDeviceFlow(String clientId, URI loginBase, URI apiBase)
    {
        this.clientId = Objects.requireNonNull(clientId, "clientId");
        this.loginBase = loginBase;
        this.apiBase = apiBase;
        this.client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    }

    public DeviceCode requestCode(String scope) throws IOException, InterruptedException
    {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", this.clientId);
        form.put("scope", scope);
        JsonObject json = this.postForm(this.loginBase.resolve("login/device/code"), form);
        String error = string(json, "error");

        if (error != null)
        {
            throw new IOException(describeError(error, string(json, "error_description")));
        }

        return new DeviceCode(
                required(json, "device_code"),
                required(json, "user_code"),
                required(json, "verification_uri"),
                json.has("expires_in") ? json.get("expires_in").getAsInt() : 900,
                json.has("interval") ? json.get("interval").getAsInt() : 5
        );
    }

    public PollResult pollOnce(DeviceCode code, int currentIntervalSeconds) throws IOException, InterruptedException
    {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", this.clientId);
        form.put("device_code", code.deviceCode());
        form.put("grant_type", GRANT_TYPE);
        return interpretTokenResponse(this.postForm(this.loginBase.resolve("login/oauth/access_token"), form), currentIntervalSeconds);
    }

    public GitHubUser fetchUser(String token) throws IOException, InterruptedException
    {
        HttpRequest request = HttpRequest.newBuilder(this.apiBase.resolve("user"))
                .timeout(TIMEOUT)
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer " + token)
                .GET()
                .build();
        HttpResponse<String> response = this.client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        if (response.statusCode() != 200)
        {
            throw new IOException("GitHub rejected the token (HTTP " + response.statusCode() + ")");
        }

        JsonObject json = parseObject(response.body());
        String id = string(json, "id");
        long numericId = 0L;

        try
        {
            numericId = id != null ? Long.parseLong(id) : 0L;
        }
        catch (NumberFormatException ignored)
        {
        }

        return new GitHubUser(required(json, "login"), numericId);
    }

    static PollResult interpretTokenResponse(JsonObject json, int currentIntervalSeconds)
    {
        String token = string(json, "access_token");

        if (token != null && !token.isBlank())
        {
            return new PollResult(PollStatus.AUTHORIZED, token, currentIntervalSeconds, null);
        }

        String error = string(json, "error");

        if (error == null)
        {
            return new PollResult(PollStatus.FAILED, null, currentIntervalSeconds, "GitHub returned neither a token nor an error");
        }

        return switch (error)
        {
            case "authorization_pending" -> new PollResult(PollStatus.PENDING, null, currentIntervalSeconds, null);
            case "slow_down" -> new PollResult(PollStatus.PENDING, null,
                    json.has("interval") ? json.get("interval").getAsInt() : currentIntervalSeconds + SLOW_DOWN_EXTRA_SECONDS, null);
            case "expired_token" -> new PollResult(PollStatus.EXPIRED, null, currentIntervalSeconds, null);
            case "access_denied" -> new PollResult(PollStatus.DENIED, null, currentIntervalSeconds, null);
            default -> new PollResult(PollStatus.FAILED, null, currentIntervalSeconds, describeError(error, string(json, "error_description")));
        };
    }

    private JsonObject postForm(URI uri, Map<String, String> form) throws IOException, InterruptedException
    {
        String body = form.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(TIMEOUT)
                .header("Accept", "application/json")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = this.client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        if (response.statusCode() >= 500)
        {
            throw new IOException("GitHub is unavailable (HTTP " + response.statusCode() + ")");
        }

        return parseObject(response.body());
    }

    private static JsonObject parseObject(String body) throws IOException
    {
        try
        {
            JsonElement element = JsonParser.parseString(body);

            if (element.isJsonObject())
            {
                return element.getAsJsonObject();
            }
        }
        catch (JsonParseException ignored)
        {
        }

        throw new IOException("Unexpected response from GitHub");
    }

    private static String describeError(String error, String description)
    {
        if ("device_flow_disabled".equals(error))
        {
            return "Device flow is not enabled for this GitHub app";
        }

        return description != null && !description.isBlank() ? description : error;
    }

    private static String string(JsonObject json, String key)
    {
        JsonElement element = json.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
    }

    private static String required(JsonObject json, String key) throws IOException
    {
        String value = string(json, key);

        if (value == null || value.isBlank())
        {
            throw new IOException("GitHub response is missing '" + key + "'");
        }

        return value;
    }

    public record GitHubUser(String login, long id)
    {
    }

    public record DeviceCode(String deviceCode, String userCode, String verificationUri, int expiresInSeconds, int intervalSeconds)
    {
    }

    public enum PollStatus
    {
        PENDING,
        AUTHORIZED,
        EXPIRED,
        DENIED,
        FAILED
    }

    public record PollResult(PollStatus status, String token, int nextIntervalSeconds, String errorMessage)
    {
    }
}
