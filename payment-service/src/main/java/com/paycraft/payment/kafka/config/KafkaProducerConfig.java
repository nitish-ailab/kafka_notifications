package com.paycraft.payment.kafka.config;

import com.paycraft.common.event.PaymentEvent;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.serializer.JsonSerializer;

import java.util.HashMap;
import java.util.Map;

/**
 * Kafka Producer Configuration.
 *
 * <h3>Interview Talking Points:</h3>
 * <ul>
 *   <li><b>acks=all</b>: Ensures the leader and all in-sync replicas (ISR)
 *       acknowledge the write. This is the strongest durability guarantee
 *       and is essential for CP (Consistency-Partition tolerance) mode.</li>
 *   <li><b>enable.idempotence=true</b>: Prevents duplicate messages caused by
 *       producer retries. Combined with acks=all, this gives us
 *       <b>exactly-once semantics</b> at the producer level.</li>
 *   <li><b>max.in.flight.requests.per.connection=5</b>: With idempotence enabled,
 *       Kafka guarantees ordering even with 5 in-flight requests (uses
 *       sequence numbers internally).</li>
 *   <li><b>retries + delivery.timeout.ms</b>: Controls retry behavior.
 *       delivery.timeout.ms is the upper bound for the total time a
 *       produce request can take (including retries).</li>
 *   <li><b>linger.ms + batch.size</b>: Batching configuration for throughput.
 *       linger.ms=20 means the producer waits up to 20ms to accumulate
 *       more messages into a batch before sending.</li>
 * </ul>
 *
 * <h3>AP vs CP Mode (Interview Gold):</h3>
 * <p>
 * <b>CP Mode (what we use here):</b><br/>
 * acks=all + enable.idempotence=true + min.insync.replicas=2 (broker-side)<br/>
 * → Guarantees no data loss, exactly-once delivery, but higher latency.
 * </p>
 * <p>
 * <b>AP Mode (for high-throughput, loss-tolerant scenarios):</b><br/>
 * acks=1 + enable.idempotence=false<br/>
 * → Leader-only ack, faster but risk of data loss if leader crashes.
 * </p>
 */
@Configuration
@Slf4j
public class KafkaProducerConfig {

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    @Bean
    public ProducerFactory<String, PaymentEvent> paymentEventProducerFactory() {
        Map<String, Object> configProps = new HashMap<>();

        // Bootstrap servers
        configProps.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);

        // Serialization
        configProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        configProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);

        // ===== EXACTLY-ONCE PRODUCER SEMANTICS (CP Mode) =====
        // All ISR replicas must acknowledge
        configProps.put(ProducerConfig.ACKS_CONFIG, "all");
        // Enable idempotent producer (dedup via sequence numbers)
        configProps.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        // Max in-flight requests (safe with idempotence)
        configProps.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 5);

        // ===== RETRY & DELIVERY =====
        configProps.put(ProducerConfig.RETRIES_CONFIG, Integer.MAX_VALUE);
        configProps.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 120000); // 2 minutes
        configProps.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 30000);   // 30 seconds
        configProps.put(ProducerConfig.RETRY_BACKOFF_MS_CONFIG, 100);

        // ===== BATCHING FOR THROUGHPUT =====
        configProps.put(ProducerConfig.BATCH_SIZE_CONFIG, 16384);  // 16 KB
        configProps.put(ProducerConfig.LINGER_MS_CONFIG, 20);      // Wait up to 20ms
        configProps.put(ProducerConfig.COMPRESSION_TYPE_CONFIG, "snappy"); // Compression
        configProps.put(ProducerConfig.BUFFER_MEMORY_CONFIG, 33554432); // 32 MB buffer

        log.info("Kafka producer configured | bootstrapServers={} | acks=all | idempotence=true",
                bootstrapServers);

        return new DefaultKafkaProducerFactory<>(configProps);
    }

    @Bean
    public KafkaTemplate<String, PaymentEvent> paymentEventKafkaTemplate(
            ProducerFactory<String, PaymentEvent> producerFactory) {
        KafkaTemplate<String, PaymentEvent> template = new KafkaTemplate<>(producerFactory);
        template.setObservationEnabled(true); // Enable Micrometer tracing
        return template;
    }
}