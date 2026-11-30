package dev.overdrive.profiler;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpikeSamplerTest {
    private static SpikeSampler.Sample sample(Section section, String... calls) {
        StackTraceElement[] stack = new StackTraceElement[calls.length];
        for (int i = 0; i < calls.length; i++) {
            int dot = calls[i].lastIndexOf('.');
            stack[i] = new StackTraceElement(calls[i].substring(0, dot), calls[i].substring(dot + 1), null, -1);
        }
        return new SpikeSampler.Sample(section, stack);
    }

    @Test
    void listsTheMostCommonPlacesFirstAndCountsTheRest() {
        List<SpikeSampler.Sample> samples = new ArrayList<>();
        samples.add(sample(Section.TICK, "a.Rare.one"));
        for (int i = 0; i < 3; i++) {
            samples.add(sample(Section.OTHER, "some.mod.Lights.update", "net.minecraft.class_761.method_22710"));
        }
        samples.add(sample(Section.TICK, "a.Rare.two"));
        samples.add(sample(Section.TICK, "a.Rare.three"));
        samples.add(sample(Section.PACKETS, "a.Rare.four"));
        samples.add(sample(Section.PACKETS, "a.Rare.four"));

        assertEquals(List.of(
                "  3x other: some.mod.Lights.update < class_761.method_22710",
                "  2x packets: a.Rare.four",
                "  1x tick: a.Rare.one",
                "  1x tick: a.Rare.two",
                "  1x elsewhere"), SpikeSampler.describe(samples));
    }

    @Test
    void keepsOnlyTheTenInnermostCalls() {
        String[] calls = new String[12];
        for (int i = 0; i < calls.length; i++) {
            calls[i] = "a.B.m" + i;
        }

        assertEquals(List.of("  1x hud: a.B.m0 < a.B.m1 < a.B.m2 < a.B.m3 < a.B.m4 < a.B.m5 < a.B.m6 < a.B.m7 < a.B.m8 < a.B.m9"),
                SpikeSampler.describe(List.of(sample(Section.HUD, calls))));
    }
}
