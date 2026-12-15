package me.arnavpmr.lvc.core.git.auth;

import java.net.URI;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.LvcPlayerIdentity;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;

public final class LvcGitHubAuth
{
    public static final String CLIENT_ID = "Ov23li65027cszI7oQJp";
    public static final String SCOPE = "repo";
    public static final String DEFAULT_TOKEN_FILE = "gitmatica/github-token.json";
    private static final String TOKEN_USERNAME = "x-access-token";

    private LvcGitHubAuth()
    {
    }

    public static Path resolveTokenFile(Path configDirectory, @Nullable String configuredPath)
    {
        String value = configuredPath == null || configuredPath.isBlank() ? DEFAULT_TOKEN_FILE : configuredPath.trim();
        return configDirectory.resolve(value).normalize();
    }

    public static boolean isGitHubHttpsRemote(@Nullable String remoteUrl)
    {
        if (remoteUrl == null || remoteUrl.isBlank())
        {
            return false;
        }

        try
        {
            URI uri = URI.create(remoteUrl.trim());
            String host = uri.getHost();
            return "https".equalsIgnoreCase(uri.getScheme()) && host != null && host.toLowerCase(Locale.ROOT).equals("github.com");
        }
        catch (IllegalArgumentException e)
        {
            return false;
        }
    }

    @Nullable
    public static CredentialsProvider credentialsFor(@Nullable String remoteUrl, LvcGitHubTokenStore store)
    {
        if (!isGitHubHttpsRemote(remoteUrl))
        {
            return null;
        }

        Optional<LvcGitHubTokenStore.StoredLogin> login = store.load();
        return login.map(stored -> new UsernamePasswordCredentialsProvider(TOKEN_USERNAME, stored.token())).orElse(null);
    }

    public static PersonIdent commitAuthor(LvcPlayerIdentity player, LvcGitHubTokenStore store)
    {
        return store.load()
                .filter(stored -> !stored.login().isBlank())
                .map(stored -> new PersonIdent(stored.login(), stored.noreplyEmail()))
                .orElseGet(player::toPersonIdent);
    }
}
