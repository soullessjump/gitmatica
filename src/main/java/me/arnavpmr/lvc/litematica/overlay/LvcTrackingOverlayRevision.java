package me.arnavpmr.lvc.litematica.overlay;

import javax.annotation.Nullable;

public enum LvcTrackingOverlayRevision
{
    CURRENT("current"),
    PARENT("parent"),
    COMPARED("compared");

    private final String serializedName;

    LvcTrackingOverlayRevision(String serializedName)
    {
        this.serializedName = serializedName;
    }

    static LvcTrackingOverlayRevision of(@Nullable String serializedName)
    {
        for (LvcTrackingOverlayRevision revision : values())
        {
            if (revision.serializedName.equals(serializedName))
            {
                return revision;
            }
        }

        return CURRENT;
    }

    String serializedName()
    {
        return this.serializedName;
    }
}
