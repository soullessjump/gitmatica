package me.arnavpmr.lvc.core.git;

import javax.annotation.Nullable;

public record LvcMergeBlockPayload(String blockState, @Nullable byte[] blockEntityNbt)
{
    @Override
    public byte[] blockEntityNbt()
    {
        return this.blockEntityNbt == null ? null : this.blockEntityNbt.clone();
    }
}
