package me.arnavpmr.lvc.core.placement;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.core.model.LvcTurn;
import me.arnavpmr.lvc.core.storage.LvcAtomicFiles;

public final class LvcPlacementMemory
{
    public static final String FILE_NAME = "placements.json";
    private static final int FORMAT_VERSION = 1;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;

    public LvcPlacementMemory(Path file)
    {
        this.file = Objects.requireNonNull(file, "file");
    }

    public static String projectKey(Path gameDirectory, Path repositoryDirectory)
    {
        Path game = gameDirectory.toAbsolutePath().normalize();
        Path repository = repositoryDirectory.toAbsolutePath().normalize();
        Path key = repository.startsWith(game) ? game.relativize(repository) : repository;
        return key.toString().replace('\\', '/');
    }

    @Nullable
    public synchronized LvcSitePlacement find(String world, String project, String dimension)
    {
        List<Entry> entries = this.read();

        if (entries == null)
        {
            return null;
        }

        for (Entry entry : entries)
        {
            if (entry.isFor(world, project, dimension))
            {
                return entry.placement();
            }
        }

        return null;
    }

    public synchronized boolean remember(String world, String project, LvcSitePlacement placement)
    {
        List<Entry> entries = this.readForUpdate();
        entries.removeIf(entry -> entry.isFor(world, project, placement.dimension()));
        entries.add(new Entry(world, project, placement.dimension(), placement.origin(),
                placement.turn().rotation().id(), placement.turn().mirror().id()));
        return this.write(entries);
    }

    public synchronized boolean forgetProject(String project)
    {
        List<Entry> entries = this.read();

        if (entries == null || !entries.removeIf(entry -> entry.project().equals(project)))
        {
            return true;
        }

        return this.write(entries);
    }

    private List<Entry> readForUpdate()
    {
        List<Entry> entries = this.read();

        if (entries != null)
        {
            return entries;
        }

        try
        {
            LvcAtomicFiles.moveReplacing(this.file, this.file.resolveSibling(this.file.getFileName() + ".unreadable"));
        }
        catch (IOException e)
        {
            LvcDiagnostics.warn("LvcPlacementMemory: could not set aside unreadable file='{}' error='{}'", this.file, e.getMessage());
        }

        return new ArrayList<>();
    }

    @Nullable
    private List<Entry> read()
    {
        List<Entry> entries = new ArrayList<>();

        if (!Files.exists(this.file))
        {
            return entries;
        }

        try
        {
            JsonObject root = JsonParser.parseString(Files.readString(this.file, StandardCharsets.UTF_8)).getAsJsonObject();

            if (root.get("version").getAsInt() != FORMAT_VERSION)
            {
                throw new JsonParseException("unsupported version " + root.get("version"));
            }

            for (JsonElement element : root.getAsJsonArray("placements"))
            {
                Entry entry = Entry.read(element);

                if (entry != null)
                {
                    entries.add(entry);
                }
            }

            return entries;
        }
        catch (IOException | RuntimeException e)
        {
            LvcDiagnostics.warn("LvcPlacementMemory: ignored unreadable file='{}' error='{}'", this.file, e.getMessage());
            return null;
        }
    }

    private boolean write(List<Entry> entries)
    {
        JsonArray placements = new JsonArray();
        entries.forEach(entry -> placements.add(GSON.toJsonTree(entry)));
        JsonObject root = new JsonObject();
        root.addProperty("version", FORMAT_VERSION);
        root.add("placements", placements);

        try
        {
            LvcAtomicFiles.writeUtf8(this.file, GSON.toJson(root));
            return true;
        }
        catch (IOException e)
        {
            LvcDiagnostics.warn("LvcPlacementMemory: could not write file='{}' error='{}'", this.file, e.getMessage());
            return false;
        }
    }

    private record Entry(String world, String project, String dimension, List<Integer> origin, String rotation, String mirror)
    {
        @Nullable
        private static Entry read(JsonElement element)
        {
            try
            {
                Entry entry = GSON.fromJson(element, Entry.class);
                Objects.requireNonNull(entry.world(), "world");
                Objects.requireNonNull(entry.project(), "project");
                entry.placement();
                return entry;
            }
            catch (RuntimeException e)
            {
                LvcDiagnostics.warn("LvcPlacementMemory: ignored invalid entry error='{}'", e.getMessage());
                return null;
            }
        }

        private LvcSitePlacement placement()
        {
            return new LvcSitePlacement(this.dimension, this.origin,
                    new LvcTurn(
                    this.rotation == null ? LvcTurn.Rotation.NONE : LvcTurn.Rotation.fromId(this.rotation),
                    this.mirror == null ? LvcTurn.Mirror.NONE : LvcTurn.Mirror.fromId(this.mirror)));
        }

        private boolean isFor(String world, String project, String dimension)
        {
            return this.world.equals(world) && this.project.equals(project) && this.dimension.equals(dimension);
        }
    }
}
