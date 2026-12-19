package dev.asf.platform.kernel;

/** How much scrutiny a change needs, from 0 for the least to 3 for the most. */
public record RiskTier(int level) implements Comparable<RiskTier> {

    public static final RiskTier LOWEST = new RiskTier(0);
    public static final RiskTier HIGHEST = new RiskTier(3);

    public RiskTier {
        if (level < 0 || level > 3) {
            throw new IllegalArgumentException("A risk tier is a number from 0 to 3: " + level);
        }
    }

    public boolean atLeast(RiskTier other) {
        return level >= other.level;
    }

    /** The higher of the two. */
    public RiskTier max(RiskTier other) {
        return level >= other.level ? this : other;
    }

    @Override
    public int compareTo(RiskTier other) {
        return Integer.compare(level, other.level);
    }

    @Override
    public String toString() {
        return "tier " + level;
    }
}
