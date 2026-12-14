package com.pasoclaro.api.persistence;
import java.time.*;
/** Shared wall and monotonic bounds for every call in a cleanup pass. */
public final class CleanupBudget {
    private final Clock clock;private final Instant deadline;private final long end;
    public CleanupBudget(Clock clock,Duration duration){
        this.clock=clock;this.deadline=clock.instant().plus(duration);this.end=System.nanoTime()+duration.toNanos();
    }
    public Instant deadline(){return deadline;}
    public Duration remaining(){
        long left=Math.min(end-System.nanoTime(),Duration.between(clock.instant(),deadline).toNanos());
        if(left<=0)throw new IllegalStateException("Plazo de limpieza agotado");
        return Duration.ofNanos(left);
    }
}
