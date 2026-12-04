package com.example.f1app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class dataChainTest {

    private static final dataChain.Poster NOW = new dataChain.Poster() {
        @Override
        public void post(Runnable task) {
            task.run();
        }
    };

    private static dataChain.Source<String> source(final String name,
                                                   final dataChain.Outcome<String> outcome,
                                                   final AtomicInteger asked) {
        return new dataChain.Source<String>() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public void load(dataChain.Callback<String> callback) {
                asked.incrementAndGet();
                callback.onOutcome(outcome);
            }
        };
    }

    private static dataChain.Outcome<String> run(List<dataChain.Source<String>> sources,
                                                 AtomicInteger delivered) {
        final AtomicReference<dataChain.Outcome<String>> result = new AtomicReference<>();
        final AtomicInteger count = delivered;

        dataChain.run(sources, NOW, new dataChain.Callback<String>() {
            @Override
            public void onOutcome(dataChain.Outcome<String> outcome) {
                count.incrementAndGet();
                result.set(outcome);
            }
        });

        return result.get();
    }

    @Test
    public void aCompleteAnswerEndsTheChain() {
        AtomicInteger first = new AtomicInteger();
        AtomicInteger second = new AtomicInteger();
        AtomicInteger delivered = new AtomicInteger();

        dataChain.Outcome<String> result = run(Arrays.asList(
                source("one", dataChain.Outcome.complete("a", "one"), first),
                source("two", dataChain.Outcome.complete("b", "two"), second)), delivered);

        assertEquals("a", result.value);
        assertEquals(dataChain.Quality.COMPLETE, result.quality);
        assertEquals(1, first.get());
        assertEquals(0, second.get());
        assertEquals(1, delivered.get());
    }

    @Test
    public void aPartialAnswerIsKeptWhenTheNextSourceHasNothing() {
        AtomicInteger asked = new AtomicInteger();
        AtomicInteger delivered = new AtomicInteger();

        dataChain.Outcome<String> result = run(Arrays.asList(
                source("one", dataChain.Outcome.partial("p", "one"), asked),
                source("two", dataChain.Outcome.<String>none("two"), asked)), delivered);

        assertEquals("p", result.value);
        assertEquals(dataChain.Quality.PARTIAL, result.quality);
        assertEquals("one", result.source);
        assertEquals(2, asked.get());
    }

    @Test
    public void aLaterCompleteAnswerBeatsAnEarlierPartialOne() {
        AtomicInteger asked = new AtomicInteger();

        dataChain.Outcome<String> result = run(Arrays.asList(
                source("one", dataChain.Outcome.partial("p", "one"), asked),
                source("two", dataChain.Outcome.complete("c", "two"), asked)),
                new AtomicInteger());

        assertEquals("c", result.value);
        assertEquals("two", result.source);
    }

    @Test
    public void theFirstPartialAnswerIsTheOneKept() {
        AtomicInteger asked = new AtomicInteger();

        dataChain.Outcome<String> result = run(Arrays.asList(
                source("one", dataChain.Outcome.partial("first", "one"), asked),
                source("two", dataChain.Outcome.partial("second", "two"), asked)),
                new AtomicInteger());

        assertEquals("first", result.value);
    }

    @Test
    public void anEmptyAnswerIsOnlyTheLastResort() {
        AtomicInteger asked = new AtomicInteger();

        dataChain.Outcome<String> onlyEmpty = run(Arrays.asList(
                source("one", dataChain.Outcome.empty("e", "one"), asked),
                source("two", dataChain.Outcome.<String>none("two"), asked)),
                new AtomicInteger());

        assertEquals("e", onlyEmpty.value);
        assertEquals(dataChain.Quality.NONE, onlyEmpty.quality);

        dataChain.Outcome<String> withPartial = run(Arrays.asList(
                source("one", dataChain.Outcome.empty("e", "one"), asked),
                source("two", dataChain.Outcome.partial("p", "two"), asked)),
                new AtomicInteger());

        assertEquals("p", withPartial.value);
    }

    @Test
    public void aSourceThatThrowsIsSkipped() {
        AtomicInteger asked = new AtomicInteger();

        dataChain.Source<String> broken = new dataChain.Source<String>() {
            @Override
            public String name() {
                return "broken";
            }

            @Override
            public void load(dataChain.Callback<String> callback) {
                throw new IllegalStateException("boom");
            }
        };

        dataChain.Outcome<String> result = run(Arrays.asList(broken,
                source("two", dataChain.Outcome.complete("ok", "two"), asked)),
                new AtomicInteger());

        assertEquals("ok", result.value);
    }

    @Test
    public void whenNobodyAnswersTheValueIsNull() {
        AtomicInteger asked = new AtomicInteger();
        AtomicInteger delivered = new AtomicInteger();

        dataChain.Outcome<String> result = run(Arrays.asList(
                source("one", dataChain.Outcome.<String>none("one"), asked),
                source("two", dataChain.Outcome.<String>none("two"), asked)), delivered);

        assertNull(result.value);
        assertEquals(dataChain.Quality.NONE, result.quality);
        assertEquals(1, delivered.get());
    }

    @Test
    public void aSourceThatAnswersTwiceIsHeardOnce() {
        AtomicInteger delivered = new AtomicInteger();

        dataChain.Source<String> twice = new dataChain.Source<String>() {
            @Override
            public String name() {
                return "twice";
            }

            @Override
            public void load(dataChain.Callback<String> callback) {
                callback.onOutcome(dataChain.Outcome.partial("first", "twice"));
                callback.onOutcome(dataChain.Outcome.complete("second", "twice"));
            }
        };

        dataChain.Outcome<String> result = run(Arrays.asList(twice), delivered);

        assertEquals("first", result.value);
        assertEquals(1, delivered.get());
    }
}
