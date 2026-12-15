package me.arnavpmr.lvc.core.git.auth;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Objects;
import java.util.Optional;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

public final class LvcGitHubTokenStore
{
    private final Path file;

    public LvcGitHubTokenStore(Path file)
    {
        this.file = Objects.requireNonNull(file, "file");
    }

    public Path file()
    {
        return this.file;
    }

    public Optional<StoredLogin> load()
    {
        if (!Files.isRegularFile(this.file))
        {
            return Optional.empty();
        }

        try
        {
            JsonElement element = JsonParser.parseString(Files.readString(this.file, StandardCharsets.UTF_8));

            if (!element.isJsonObject())
            {
                return Optional.empty();
            }

            JsonObject json = element.getAsJsonObject();
            JsonElement token = json.get("token");

            if (token == null || !token.isJsonPrimitive() || token.getAsString().isBlank())
            {
                return Optional.empty();
            }

            JsonElement login = json.get("login");
            JsonElement id = json.get("id");
            return Optional.of(new StoredLogin(
                    token.getAsString(),
                    login != null && login.isJsonPrimitive() ? login.getAsString() : "",
                    id != null && id.isJsonPrimitive() && id.getAsJsonPrimitive().isNumber() ? id.getAsLong() : 0L));
        }
        catch (IOException | JsonParseException | IllegalStateException e)
        {
            return Optional.empty();
        }
    }

    public void save(StoredLogin login) throws IOException
    {
        Path parent = this.file.toAbsolutePath().getParent();

        if (parent != null)
        {
            Files.createDirectories(parent);
        }

        JsonObject json = new JsonObject();
        json.addProperty("token", login.token());
        json.addProperty("login", login.login());
        json.addProperty("id", login.id());
        Path temp = this.file.resolveSibling(this.file.getFileName() + ".tmp");
        Files.writeString(temp, json.toString(), StandardCharsets.UTF_8);
        restrictToOwner(temp);

        try
        {
            Files.move(temp, this.file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        }
        catch (AtomicMoveNotSupportedException e)
        {
            Files.move(temp, this.file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public void clear() throws IOException
    {
        Files.deleteIfExists(this.file);
    }

    private static void restrictToOwner(Path path)
    {
        try
        {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
        }
        catch (UnsupportedOperationException | IOException ignored)
        {
        }
    }

    public record StoredLogin(String token, String login, long id)
    {
        public String noreplyEmail()
        {
            return this.id > 0 ? this.id + "+" + this.login + "@users.noreply.github.com" : this.login + "@users.noreply.github.com";
        }

        @Override
        public String toString()
        {
            return "StoredLogin[login=" + this.login + "]";
        }
    }
}
