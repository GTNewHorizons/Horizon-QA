package com.gtnewhorizons.horizonqa.client;

import static com.gtnewhorizons.horizonqa.client.ClientTaskQueue.Phase.END;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.junit.Test;

public class ClientTaskQueueTest {

    @Test
    public void cancellationCleansUpOnDispatchBeforeTheNextTask() {
        ClientTaskQueue queue = new ClientTaskQueue();
        List<String> events = new ArrayList<>();
        CompletableFuture<Boolean> gesture = queue.submitWhenReady(END, () -> {
            events.add("press");
            return false;
        }, () -> events.add("complete"), () -> events.add("release"));
        queue.submit(END, () -> events.add("next"));

        queue.dispatch(END);
        assertTrue(gesture.cancel(false));
        assertEquals(Collections.singletonList("press"), events);

        queue.dispatch(END);
        queue.dispatch(END);
        assertEquals(Arrays.asList("press", "release", "next"), events);
    }
}
