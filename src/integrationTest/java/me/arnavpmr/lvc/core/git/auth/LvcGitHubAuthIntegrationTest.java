package me.arnavpmr.lvc.core.git.auth;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import me.arnavpmr.lvc.core.LvcPlayerIdentity;
import me.arnavpmr.lvc.core.storage.LvcRepository;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.revwalk.RevCommit;

public final class LvcGitHubAuthIntegrationTest
{
    private LvcGitHubAuthIntegrationTest()
    {
    }

    public static void runAll() throws Exception
    {
        run("github token responses map to poll states", LvcGitHubAuthIntegrationTest::tokenResponsesMapToPollStates);
        run("github token store round-trips, clears and ignores corrupt files", LvcGitHubAuthIntegrationTest::tokenStoreRoundTrips);
        run("github credentials apply only to github https remotes with a token", LvcGitHubAuthIntegrationTest::credentialsApplyOnlyToGitHub);
        run("github token file path resolves against the config folder", LvcGitHubAuthIntegrationTest::tokenFileResolves);
        run("github login session saves the token after authorization", LvcGitHubAuthIntegrationTest::loginSessionSavesToken);
        run("github login session reports a disabled device flow", LvcGitHubAuthIntegrationTest::loginSessionReportsDisabledDeviceFlow);
        run("github sign-in makes the GitHub account the commit author", LvcGitHubAuthIntegrationTest::gitHubAccountIsCommitAuthor);
    }

    private static void tokenResponsesMapToPollStates()
    {
        assertEquals(LvcGitHubDeviceFlow.PollStatus.PENDING, poll("{\"error\":\"authorization_pending\"}", 5).status(), "pending");
        LvcGitHubDeviceFlow.PollResult slow = poll("{\"error\":\"slow_down\"}", 5);
        assertEquals(LvcGitHubDeviceFlow.PollStatus.PENDING, slow.status(), "slow_down keeps waiting");
        assertEquals(10, slow.nextIntervalSeconds(), "slow_down adds five seconds");
        assertEquals(12, poll("{\"error\":\"slow_down\",\"interval\":12}", 5).nextIntervalSeconds(), "slow_down uses server interval");
        assertEquals(LvcGitHubDeviceFlow.PollStatus.EXPIRED, poll("{\"error\":\"expired_token\"}", 5).status(), "expired");
        assertEquals(LvcGitHubDeviceFlow.PollStatus.DENIED, poll("{\"error\":\"access_denied\"}", 5).status(), "denied");
        LvcGitHubDeviceFlow.PollResult ok = poll("{\"access_token\":\"gho_abc\",\"token_type\":\"bearer\"}", 5);
        assertEquals(LvcGitHubDeviceFlow.PollStatus.AUTHORIZED, ok.status(), "authorized");
        assertEquals("gho_abc", ok.token(), "token");
        LvcGitHubDeviceFlow.PollResult other = poll("{\"error\":\"incorrect_client_credentials\",\"error_description\":\"bad client\"}", 5);
        assertEquals(LvcGitHubDeviceFlow.PollStatus.FAILED, other.status(), "unknown error fails");
        assertEquals("bad client", other.errorMessage(), "error description is shown");
    }

    private static void tokenStoreRoundTrips() throws Exception
    {
        Path dir = Files.createTempDirectory("gitmatica-token");
        LvcGitHubTokenStore store = new LvcGitHubTokenStore(dir.resolve("nested/token.json"));
        assertTrue(store.load().isEmpty(), "missing file has no login");

        store.save(new LvcGitHubTokenStore.StoredLogin("gho_secret", "octocat", 583231L));
        LvcGitHubTokenStore.StoredLogin loaded = store.load().orElseThrow();
        assertEquals("gho_secret", loaded.token(), "token round-trips");
        assertEquals("octocat", loaded.login(), "login round-trips");
        assertEquals(583231L, loaded.id(), "id round-trips");
        assertTrue(!loaded.toString().contains("gho_secret"), "toString must not reveal the token");
        assertTrue(!Files.exists(dir.resolve("nested/token.json.tmp")), "temp file is moved away");

        store.clear();
        assertTrue(store.load().isEmpty(), "cleared store has no login");
        store.clear();

        Files.writeString(store.file(), "not json", StandardCharsets.UTF_8);
        assertTrue(store.load().isEmpty(), "corrupt file is ignored");
    }

    private static void credentialsApplyOnlyToGitHub() throws Exception
    {
        assertTrue(LvcGitHubAuth.isGitHubHttpsRemote("https://github.com/owner/repo.git"), "github https");
        assertTrue(LvcGitHubAuth.isGitHubHttpsRemote(" https://GitHub.com/owner/repo "), "case and spaces");
        assertTrue(!LvcGitHubAuth.isGitHubHttpsRemote("http://github.com/owner/repo"), "plain http");
        assertTrue(!LvcGitHubAuth.isGitHubHttpsRemote("https://github.com.evil.example/owner/repo"), "look-alike host");
        assertTrue(!LvcGitHubAuth.isGitHubHttpsRemote("https://gitlab.com/owner/repo"), "other host");
        assertTrue(!LvcGitHubAuth.isGitHubHttpsRemote("file:///tmp/repo"), "file remote");
        assertTrue(!LvcGitHubAuth.isGitHubHttpsRemote(null), "no remote");

        Path dir = Files.createTempDirectory("gitmatica-creds");
        LvcGitHubTokenStore store = new LvcGitHubTokenStore(dir.resolve("token.json"));
        assertTrue(LvcGitHubAuth.credentialsFor("https://github.com/o/r", store) == null, "no token, no credentials");
        store.save(new LvcGitHubTokenStore.StoredLogin("gho_x", "me", 1L));
        assertTrue(LvcGitHubAuth.credentialsFor("https://github.com/o/r", store) != null, "token gives credentials");
        assertTrue(LvcGitHubAuth.credentialsFor("https://gitlab.com/o/r", store) == null, "token is not sent to other hosts");
    }

    private static void gitHubAccountIsCommitAuthor() throws Exception
    {
        LvcPlayerIdentity player = new LvcPlayerIdentity("Steve", UUID.fromString("00000000-0000-0000-0000-000000000001"));
        Path dir = Files.createTempDirectory("gitmatica-author");
        LvcGitHubTokenStore store = new LvcGitHubTokenStore(dir.resolve("token.json"));
        assertEquals("Steve", LvcGitHubAuth.commitAuthor(player, store).getName(), "signed out uses the player name");

        Files.writeString(store.file(), "{\"token\":\"gho_old\",\"login\":\"octocat\"}", StandardCharsets.UTF_8);
        assertEquals("octocat@users.noreply.github.com", LvcGitHubAuth.commitAuthor(player, store).getEmailAddress(), "token file without id still gives a noreply email");

        store.save(new LvcGitHubTokenStore.StoredLogin("gho_x", "octocat", 583231L));
        PersonIdent author = LvcGitHubAuth.commitAuthor(player, store);
        assertEquals("octocat", author.getName(), "signed in uses the GitHub login");
        assertEquals("583231+octocat@users.noreply.github.com", author.getEmailAddress(), "signed in uses the GitHub noreply email");

        Path repoDir = Files.createTempDirectory("gitmatica-author-repo");
        Files.writeString(repoDir.resolve("a.txt"), "a", StandardCharsets.UTF_8);
        LvcRepository.setAuthorSource(identity -> LvcGitHubAuth.commitAuthor(identity, store));

        try
        {
            RevCommit commit = LvcRepository.commitFilePatternsWithParents(repoDir, player, "first", List.of("a.txt"), List.of(), false);
            assertEquals("octocat", commit.getAuthorIdent().getName(), "commit author is the GitHub login");
            assertEquals("583231+octocat@users.noreply.github.com", commit.getAuthorIdent().getEmailAddress(), "commit email is the GitHub noreply email");
        }
        finally
        {
            LvcRepository.setAuthorSource(LvcPlayerIdentity::toPersonIdent);
        }
    }

    private static void tokenFileResolves()
    {
        Path config = Path.of("config").toAbsolutePath();
        assertEquals(config.resolve(LvcGitHubAuth.DEFAULT_TOKEN_FILE).normalize(), LvcGitHubAuth.resolveTokenFile(config, ""), "blank uses default");
        assertEquals(config.resolve("secrets/gh.json").normalize(), LvcGitHubAuth.resolveTokenFile(config, " secrets/gh.json "), "relative path");
        Path absolute = Path.of("elsewhere", "gh.json").toAbsolutePath();
        assertEquals(absolute.normalize(), LvcGitHubAuth.resolveTokenFile(config, absolute.toString()), "absolute path is kept");
    }

    private static void loginSessionSavesToken() throws Exception
    {
        Deque<String> tokenReplies = new ArrayDeque<>();
        tokenReplies.add("{\"error\":\"authorization_pending\"}");
        tokenReplies.add("{\"access_token\":\"gho_final\",\"token_type\":\"bearer\",\"scope\":\"repo\"}");
        AtomicReference<String> codeRequestBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/login/device/code", exchange ->
        {
            codeRequestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            reply(exchange, "{\"device_code\":\"dev123\",\"user_code\":\"ABCD-1234\",\"verification_uri\":\"https://github.com/login/device\",\"expires_in\":900,\"interval\":1}");
        });
        server.createContext("/login/oauth/access_token", exchange ->
        {
            String reply;

            synchronized (tokenReplies)
            {
                reply = tokenReplies.size() > 1 ? tokenReplies.poll() : tokenReplies.peek();
            }

            reply(exchange, reply);
        });
        server.createContext("/user", exchange ->
        {
            boolean authorized = "Bearer gho_final".equals(exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.sendResponseHeaders(authorized ? 200 : 401, 0);

            try (OutputStream out = exchange.getResponseBody())
            {
                out.write((authorized ? "{\"login\":\"octocat\",\"id\":583231}" : "{}").getBytes(StandardCharsets.UTF_8));
            }
        });
        server.start();

        try
        {
            URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
            Path dir = Files.createTempDirectory("gitmatica-session");
            LvcGitHubTokenStore store = new LvcGitHubTokenStore(dir.resolve("token.json"));
            LvcGitHubLoginSession session = new LvcGitHubLoginSession(new LvcGitHubDeviceFlow("client-1", base, base), store, 10L);
            AtomicReference<LvcGitHubDeviceFlow.DeviceCode> shown = new AtomicReference<>();
            session.start(shown::set);
            session.join(10_000L);

            assertEquals(LvcGitHubLoginSession.Phase.AUTHORIZED, session.snapshot().phase(), "session finishes authorized: " + session.snapshot().error());
            assertEquals("octocat", session.snapshot().login(), "login is fetched");
            assertEquals("ABCD-1234", Objects.requireNonNull(shown.get()).userCode(), "code is handed to the screen");
            assertTrue(codeRequestBody.get().contains("client_id=client-1") && codeRequestBody.get().contains("scope=repo"), "code request carries client id and scope");
            assertEquals("gho_final", store.load().orElseThrow().token(), "token is saved");
            assertEquals(583231L, store.load().orElseThrow().id(), "GitHub user id is saved");
        }
        finally
        {
            server.stop(0);
        }
    }

    private static void loginSessionReportsDisabledDeviceFlow() throws Exception
    {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/login/device/code", exchange -> reply(exchange, "{\"error\":\"device_flow_disabled\"}"));
        server.start();

        try
        {
            URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
            Path dir = Files.createTempDirectory("gitmatica-session-fail");
            LvcGitHubTokenStore store = new LvcGitHubTokenStore(dir.resolve("token.json"));
            LvcGitHubLoginSession session = new LvcGitHubLoginSession(new LvcGitHubDeviceFlow("client-1", base, base), store, 10L);
            session.start(code -> { });
            session.join(10_000L);

            assertEquals(LvcGitHubLoginSession.Phase.FAILED, session.snapshot().phase(), "session fails");
            assertTrue(String.valueOf(session.snapshot().error()).contains("Device flow is not enabled"), "error explains the cause");
            assertTrue(store.load().isEmpty(), "nothing is saved");
        }
        finally
        {
            server.stop(0);
        }
    }

    private static LvcGitHubDeviceFlow.PollResult poll(String json, int interval)
    {
        JsonObject object = JsonParser.parseString(json).getAsJsonObject();
        return LvcGitHubDeviceFlow.interpretTokenResponse(object, interval);
    }

    private static void reply(HttpExchange exchange, String body) throws IOException
    {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);

        try (OutputStream out = exchange.getResponseBody())
        {
            out.write(bytes);
        }
    }

    private static void run(String name, ThrowingRunnable test) throws Exception
    {
        try
        {
            test.run();
            System.out.println("[PASS] " + name);
        }
        catch (Throwable throwable)
        {
            System.err.println("[FAIL] " + name);
            throwable.printStackTrace(System.err);

            if (throwable instanceof Exception exception)
            {
                throw exception;
            }

            throw new RuntimeException(throwable);
        }
    }

    private static void assertEquals(Object expected, Object actual, String message)
    {
        if (!Objects.equals(expected, actual))
        {
            throw new AssertionError(message + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static void assertTrue(boolean condition, String message)
    {
        if (!condition)
        {
            throw new AssertionError(message);
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable
    {
        void run() throws Exception;
    }
}
