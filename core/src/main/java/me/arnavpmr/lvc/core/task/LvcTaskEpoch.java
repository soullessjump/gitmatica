package me.arnavpmr.lvc.core.task;

public record LvcTaskEpoch(long value)
{
    public static LvcTaskEpoch capture()
    {
        return new LvcTaskEpoch(LvcTaskRegistry.currentWorldEpoch());
    }

    public boolean isCurrent()
    {
        return LvcTaskRegistry.isCurrentWorldEpoch(this.value);
    }
}
