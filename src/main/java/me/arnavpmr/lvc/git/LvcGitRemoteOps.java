package me.arnavpmr.lvc.git;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.PushResult;

public final class LvcGitRemoteOps
{
    private static volatile Function<String, CredentialsProvider> credentialsSource = remoteUrl -> null;

    private LvcGitRemoteOps()
    {
    }

    public static void setCredentialsSource(Function<String, CredentialsProvider> source)
    {
        credentialsSource = Objects.requireNonNull(source, "source");
    }

    private static CredentialsProvider credentialsFor(Git git)
    {
        return credentialsSource.apply(git.getRepository().getConfig().getString("remote", "origin", "url"));
    }

    public static boolean hasRemote(Path repositoryDirectory) throws IOException
    {
        String remoteUrl = remoteOriginUrl(repositoryDirectory);
        return remoteUrl != null && !remoteUrl.isBlank();
    }

    public static String remoteOriginUrl(Path repositoryDirectory) throws IOException
    {
        try (Git git = Git.open(repositoryDirectory.toFile()))
        {
            return git.getRepository().getConfig().getString("remote", "origin", "url");
        }
    }

    public static void setRemote(Path repositoryDirectory, String remoteUrl) throws IOException
    {
        Objects.requireNonNull(remoteUrl, "remoteUrl");

        String normalizedRemoteUrl = remoteUrl.trim();

        if (normalizedRemoteUrl.isBlank())
        {
            throw new IllegalArgumentException("Remote Git URL must not be blank");
        }

        if (isSshRemoteUrl(normalizedRemoteUrl))
        {
            throw new IllegalArgumentException("SSH remotes are not supported in this Gitmatica build. Use an HTTPS or local file remote.");
        }

        try (Git git = Git.open(repositoryDirectory.toFile()))
        {
            StoredConfig config = git.getRepository().getConfig();
            config.setString("remote", "origin", "url", normalizedRemoteUrl);
            config.setString("remote", "origin", "fetch", "+refs/heads/*:refs/remotes/origin/*");
            LvcGitBranchMetadata.configureRemoteTracking(git.getRepository(), config);
            config.save();
        }
    }

    public static List<String> push(Path repositoryDirectory) throws GitAPIException, IOException
    {
        List<String> statuses = new ArrayList<>();

        try (Git git = Git.open(repositoryDirectory.toFile()))
        {
            String branch = LvcGitBranchMetadata.pushBranchRef(git.getRepository());

            for (PushResult result : git.push().setRemote("origin").add(branch).setCredentialsProvider(credentialsFor(git)).call())
            {
                result.getRemoteUpdates().forEach(update ->
                        statuses.add(update.getRemoteName() + ": " + update.getStatus()));
            }
        }

        return List.copyOf(statuses);
    }

    public static String fetchCurrentBranch(Path repositoryDirectory) throws GitAPIException, IOException
    {
        try (Git git = Git.open(repositoryDirectory.toFile()))
        {
            Repository repository = git.getRepository();
            String branch = Repository.shortenRefName(LvcGitBranchOps.currentBranch(repository));
            git.fetch().setRemote("origin").setCredentialsProvider(credentialsFor(git)).call();
            String trackingBranch = "origin/" + branch;

            if (repository.exactRef(Constants.R_REMOTES + trackingBranch) == null)
            {
                throw new IOException("The remote has no branch '" + branch + "' to pull");
            }

            return trackingBranch;
        }
    }

    public static String describeRemoteFailure(Throwable throwable)
    {
        String message = throwable.getMessage();
        String fullMessage = collectThrowableMessages(throwable);
        String displayMessage = message != null ? message : throwable.getClass().getSimpleName();

        if (isAuthenticationFailure(fullMessage))
        {
            return displayMessage + " Sign in to GitHub from the Gitmatica settings (Sign in to GitHub button), then try again. Other HTTPS hosts that need a password are not supported yet.";
        }

        if (fullMessage.contains("ssh") || fullMessage.contains("SSH"))
        {
            return displayMessage + " SSH remotes are not supported in this Gitmatica build. Use an HTTPS or local file remote.";
        }

        return displayMessage;
    }

    public static boolean isAuthenticationFailure(Throwable throwable)
    {
        return isAuthenticationFailure(collectThrowableMessages(throwable));
    }

    private static boolean isAuthenticationFailure(String fullMessage)
    {
        return fullMessage.contains("not authorized")
                || fullMessage.contains("CredentialsProvider has been registered")
                || fullMessage.contains("Authentication is required")
                || fullMessage.contains("authentication not supported");
    }

    private static boolean isSshRemoteUrl(String remoteUrl)
    {
        String lowerUrl = remoteUrl.toLowerCase();

        if (lowerUrl.startsWith("ssh://") || lowerUrl.startsWith("git+ssh://"))
        {
            return true;
        }

        if (remoteUrl.contains("://"))
        {
            return false;
        }

        int atIndex = remoteUrl.indexOf('@');
        int colonIndex = remoteUrl.indexOf(':');
        int slashIndex = remoteUrl.indexOf('/');
        return atIndex > 0 && colonIndex > atIndex && (slashIndex < 0 || colonIndex < slashIndex);
    }

    private static String collectThrowableMessages(Throwable throwable)
    {
        StringBuilder builder = new StringBuilder();

        for (Throwable current = throwable; current != null; current = current.getCause())
        {
            if (current.getMessage() != null)
            {
                builder.append(current.getMessage()).append('\n');
            }
        }

        return builder.toString();
    }
}
