package me.arnavpmr.lvc.core.git;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.ResetCommand;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.revwalk.RevWalk;
import javax.annotation.Nullable;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.NullProgressMonitor;
import org.eclipse.jgit.lib.ProgressMonitor;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.FetchResult;
import org.eclipse.jgit.transport.PushResult;
import me.arnavpmr.lvc.core.storage.LvcRepository;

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
            String previousRemoteUrl = config.getString("remote", "origin", "url");
            config.setString("remote", "origin", "url", normalizedRemoteUrl);
            config.setString("remote", "origin", "fetch", "+refs/heads/*:refs/remotes/origin/*");
            LvcGitBranchMetadata.configureRemoteTracking(git.getRepository(), config);
            config.save();

            if (previousRemoteUrl != null && !previousRemoteUrl.equals(normalizedRemoteUrl))
            {
                forgetRemoteBranches(git.getRepository());
            }
        }
    }

    private static void forgetRemoteBranches(Repository repository) throws IOException
    {
        for (Ref ref : repository.getRefDatabase().getRefsByPrefix(Constants.R_REMOTES + "origin/"))
        {
            RefUpdate update = repository.updateRef(ref.getName(), true);
            update.setForceUpdate(true);
            RefUpdate.Result result = update.delete();

            if (result != RefUpdate.Result.FORCED)
            {
                throw new IOException("Could not forget remote branch " + ref.getName() + ": " + result);
            }
        }
    }

    public static List<String> push(Path repositoryDirectory) throws GitAPIException, IOException
    {
        return push(repositoryDirectory, NullProgressMonitor.INSTANCE);
    }

    public static List<String> push(Path repositoryDirectory, ProgressMonitor monitor) throws GitAPIException, IOException
    {
        List<String> statuses = new ArrayList<>();

        try (Git git = Git.open(repositoryDirectory.toFile()))
        {
            String branch = LvcGitBranchMetadata.pushBranchRef(git.getRepository());

            for (PushResult result : git.push().setRemote("origin").add(branch).setProgressMonitor(monitor).setCredentialsProvider(credentialsFor(git)).call())
            {
                result.getRemoteUpdates().forEach(update ->
                        statuses.add(update.getRemoteName() + ": " + update.getStatus()));
            }
        }

        return List.copyOf(statuses);
    }

    public static String fetchCurrentBranch(Path repositoryDirectory) throws GitAPIException, IOException
    {
        return fetchCurrentBranch(repositoryDirectory, NullProgressMonitor.INSTANCE);
    }

    public static String fetchCurrentBranch(Path repositoryDirectory, ProgressMonitor monitor) throws GitAPIException, IOException
    {
        try (Git git = Git.open(repositoryDirectory.toFile()))
        {
            Repository repository = git.getRepository();
            String branch = Repository.shortenRefName(LvcGitBranchOps.currentBranch(repository));
            git.fetch().setRemote("origin").setProgressMonitor(monitor).setCredentialsProvider(credentialsFor(git)).call();
            String trackingBranch = "origin/" + branch;

            if (repository.exactRef(Constants.R_REMOTES + trackingBranch) == null)
            {
                throw new IOException("The remote has no branch '" + branch + "' to pull");
            }

            return trackingBranch;
        }
    }

    public static void fetchOrigin(Path repositoryDirectory) throws GitAPIException, IOException
    {
        try (Git git = Git.open(repositoryDirectory.toFile()))
        {
            git.fetch().setRemote("origin").setCredentialsProvider(credentialsFor(git)).call();
        }
    }

    @Nullable
    public static AheadBehind aheadBehind(Path repositoryDirectory) throws IOException
    {
        try (Git git = Git.open(repositoryDirectory.toFile()))
        {
            Repository repository = git.getRepository();
            String branch = LvcGitBranchMetadata.pushBranchRef(repository);
            ObjectId local = repository.resolve(branch);
            ObjectId remote = repository.resolve(Constants.R_REMOTES + "origin/" + Repository.shortenRefName(branch));

            if (local == null || remote == null)
            {
                return null;
            }

            return new AheadBehind(countOnlyIn(repository, local, remote), countOnlyIn(repository, remote, local));
        }
    }

    private static int countOnlyIn(Repository repository, ObjectId include, ObjectId exclude) throws IOException
    {
        try (RevWalk walk = new RevWalk(repository))
        {
            walk.markStart(walk.parseCommit(include));
            walk.markUninteresting(walk.parseCommit(exclude));
            int count = 0;

            while (walk.next() != null)
            {
                count++;
            }

            return count;
        }
    }

    public record AheadBehind(int ahead, int behind)
    {
    }

    public static void cloneInto(Path target, String remoteUrl) throws GitAPIException, IOException
    {
        cloneInto(target, remoteUrl, NullProgressMonitor.INSTANCE);
    }

    public static void cloneInto(Path target, String remoteUrl, ProgressMonitor monitor) throws GitAPIException, IOException
    {
        try (Git git = Git.init().setDirectory(target.toFile()).call())
        {
            Repository repository = git.getRepository();
            LvcRepository.disableLineEndingConversion(repository);
            StoredConfig config = repository.getConfig();
            // JGit's detached auto-gc keeps writing into .git after fetch returns, which blocks cleanup on failure.
            config.setBoolean(ConfigConstants.CONFIG_GC_SECTION, null, ConfigConstants.CONFIG_KEY_AUTODETACH, false);
            config.save();
            setRemote(target, remoteUrl);
            FetchResult fetch = git.fetch().setRemote("origin").setProgressMonitor(monitor).setCredentialsProvider(credentialsFor(git)).call();
            String branch = defaultBranch(fetch);
            ObjectId tip = repository.resolve(Constants.R_REMOTES + "origin/" + branch);

            if (tip == null)
            {
                throw new IOException("The remote branch '" + branch + "' was not fetched");
            }

            RefUpdate branchUpdate = repository.updateRef(Constants.R_HEADS + branch);
            branchUpdate.setNewObjectId(tip);
            branchUpdate.update();
            repository.updateRef(Constants.HEAD).link(Constants.R_HEADS + branch);
            git.reset().setMode(ResetCommand.ResetType.HARD).call();
            setRemote(target, remoteUrl);
            LvcGitBranchMetadata.rememberCurrentBranch(repository);
        }
    }

    public static String projectNameFromUrl(String remoteUrl)
    {
        String path = remoteUrl.trim().replaceAll("[/\\\\]+$", "");
        int separator = Math.max(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')), path.lastIndexOf(':'));
        String name = path.substring(separator + 1);

        if (name.toLowerCase(Locale.ROOT).endsWith(".git"))
        {
            name = name.substring(0, name.length() - 4);
        }

        return name.isBlank() || name.equals(".") || name.equals("..") ? "cloned-project" : name;
    }

    private static String defaultBranch(FetchResult fetch) throws IOException
    {
        List<String> branches = new ArrayList<>();

        for (Ref ref : fetch.getAdvertisedRefs())
        {
            if (ref.getName().startsWith(Constants.R_HEADS))
            {
                branches.add(ref.getName().substring(Constants.R_HEADS.length()));
            }
        }

        if (branches.isEmpty())
        {
            throw new IOException("The remote repository is empty");
        }

        Ref head = fetch.getAdvertisedRef(Constants.HEAD);

        if (head != null && head.isSymbolic() && head.getTarget().getName().startsWith(Constants.R_HEADS))
        {
            return head.getTarget().getName().substring(Constants.R_HEADS.length());
        }

        for (String preferred : List.of("main", "master"))
        {
            if (branches.contains(preferred))
            {
                return preferred;
            }
        }

        if (head != null && head.getObjectId() != null)
        {
            for (Ref ref : fetch.getAdvertisedRefs())
            {
                if (ref.getName().startsWith(Constants.R_HEADS) && head.getObjectId().equals(ref.getObjectId()))
                {
                    return ref.getName().substring(Constants.R_HEADS.length());
                }
            }
        }

        return branches.get(0);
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
