package com.pulsyn.agent.queue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.pulsyn.agent.probe.AgentProbeEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PersistentLocalQueueTest {

    @TempDir
    Path tempDir;

    @Test
    void persistsAndReplaysEventsPreservingTimestampsAndEventIds() throws Exception {
        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        Instant t1 = Instant.parse("2026-12-28T10:00:00Z");
        Instant t2 = Instant.parse("2026-12-28T10:00:30Z");

        PersistentLocalQueue q1 = new PersistentLocalQueue(tempDir, 100, mapper);
        q1.enqueue(new AgentProbeEvent("evt-1", 10L, "TCP", "DOWN", false, new BigDecimal("5000.00"),
                null, new BigDecimal("5000.00"), null, new BigDecimal("100.00"), "1.1.1.1", "TCP_TIMEOUT", "timeout", t1));
        q1.enqueue(new AgentProbeEvent("evt-2", 10L, "TCP", "UP", true, new BigDecimal("18.40"),
                null, new BigDecimal("18.40"), null, BigDecimal.ZERO, "1.1.1.1", null, null, t2));
        assertEquals(2, q1.size());

        // Simulate agent restart
        PersistentLocalQueue q2 = new PersistentLocalQueue(tempDir, 100, mapper);
        assertEquals(2, q2.size());
        List<AgentProbeEvent> batch = q2.peekBatch(10);
        assertEquals(2, batch.size());
        assertEquals("evt-1", batch.get(0).eventId());
        assertEquals(t1, batch.get(0).measuredAt());
        assertEquals("evt-2", batch.get(1).eventId());

        q2.removeFirst(1);
        assertEquals(1, q2.size());
        assertEquals("evt-2", q2.peekBatch(10).get(0).eventId());
    }
}
