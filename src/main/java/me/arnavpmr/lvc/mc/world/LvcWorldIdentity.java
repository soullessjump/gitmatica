package me.arnavpmr.lvc.mc.world;

import java.nio.file.Path;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.storage.LevelResource;

public final class LvcWorldIdentity
{
    private static final String DEFAULT_PORT = ":25565";

    private LvcWorldIdentity()
    {
    }

    @Nullable
    public static String current()
    {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft == null)
        {
            return null;
        }

        IntegratedServer integrated = minecraft.getSingleplayerServer();

        if (integrated != null)
        {
            return ofSave(integrated.getWorldPath(LevelResource.ROOT));
        }

        ServerData server = minecraft.getCurrentServer();

        if (server == null)
        {
            return null;
        }

        if (server.isRealm())
        {
            return "realm:" + server.name;
        }

        return server.isLan() ? ofLan(server.ip) : ofServer(server.ip);
    }

    public static String ofSave(Path saveDirectory)
    {
        return "save:" + saveDirectory.toAbsolutePath().normalize().getFileName();
    }

    public static String ofServer(String address)
    {
        String normalized = address.trim().toLowerCase(Locale.ROOT);
        return "server:" + (normalized.endsWith(DEFAULT_PORT)
                ? normalized.substring(0, normalized.length() - DEFAULT_PORT.length()) : normalized);
    }

    // A world opened to LAN gets a new port every time.
    public static String ofLan(String address)
    {
        String normalized = address.trim().toLowerCase(Locale.ROOT);
        int port = normalized.lastIndexOf(':');
        return "lan:" + (port > 0 ? normalized.substring(0, port) : normalized);
    }
}
