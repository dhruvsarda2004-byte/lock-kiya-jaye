package com.lockkiyajaye.config;

import com.lockkiyajaye.dto.SeatReleasedEvent;
import com.lockkiyajaye.events.DomainEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.*;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.kafka.support.serializer.DeserializationException;

import java.util.HashMap;
import java.util.Map;

@Configuration
@RequiredArgsConstructor
public class KafkaConfig {

    private final ObjectMapper objectMapper;

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    @Value("${app.kafka.topic.seat-released}")
    private String seatReleasedTopic;

    @Value("${app.kafka.consumer.group-id}")
    private String consumerGroupId;

    @Bean
    public NewTopic seatReleasedTopic() {
        return new NewTopic(seatReleasedTopic, 1, (short) 1);
    }

    @Bean
    public ProducerFactory<String, SeatReleasedEvent> seatReleasedProducerFactory(MeterRegistry meterRegistry) {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);

        DefaultKafkaProducerFactory<String, SeatReleasedEvent> factory = new DefaultKafkaProducerFactory<>(
            props,
            new StringSerializer(),
            new JsonSerializer<>(objectMapper)
        );
        factory.addListener(new MicrometerProducerListener<>(meterRegistry));
        return factory;
    }

    @Bean
    public KafkaTemplate<String, SeatReleasedEvent> seatReleasedKafkaTemplate(
        ProducerFactory<String, SeatReleasedEvent> seatReleasedProducerFactory
    ) {
        return new KafkaTemplate<>(seatReleasedProducerFactory);
    }

    @Bean
    public ProducerFactory<String, DomainEvent> domainEventProducerFactory(MeterRegistry meterRegistry) {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);

        DefaultKafkaProducerFactory<String, DomainEvent> factory = new DefaultKafkaProducerFactory<>(
            props,
            new StringSerializer(),
            new JsonSerializer<>(objectMapper)
        );
        factory.addListener(new MicrometerProducerListener<>(meterRegistry));
        return factory;
    }

    @Bean
    public KafkaTemplate<String, DomainEvent> domainEventKafkaTemplate(
        ProducerFactory<String, DomainEvent> domainEventProducerFactory
    ) {
        return new KafkaTemplate<>(domainEventProducerFactory);
    }

    @Bean
    public ConsumerFactory<String, SeatReleasedEvent> seatReleasedConsumerFactory(MeterRegistry meterRegistry) {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, consumerGroupId);
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");

        JsonDeserializer<SeatReleasedEvent> valueDeserializer =
            new JsonDeserializer<>(SeatReleasedEvent.class, objectMapper, false);
        valueDeserializer.addTrustedPackages("com.lockkiyajaye.dto", "*");

        ErrorHandlingDeserializer<SeatReleasedEvent> errorHandlingDeserializer =
            new ErrorHandlingDeserializer<>(valueDeserializer);

        DefaultKafkaConsumerFactory<String, SeatReleasedEvent> factory = new DefaultKafkaConsumerFactory<>(
            props,
            new StringDeserializer(),
            errorHandlingDeserializer
        );
        factory.addListener(new MicrometerConsumerListener<>(meterRegistry));
        return factory;
    }

    @Bean(name = "kafkaListenerContainerFactory")
    public ConcurrentKafkaListenerContainerFactory<String, SeatReleasedEvent> kafkaListenerContainerFactory(
        ConsumerFactory<String, SeatReleasedEvent> seatReleasedConsumerFactory,
        DefaultErrorHandler errorHandler
    ) {
        ConcurrentKafkaListenerContainerFactory<String, SeatReleasedEvent> factory =
            new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(seatReleasedConsumerFactory);
        factory.setCommonErrorHandler(errorHandler);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL);
        factory.getContainerProperties().setObservationEnabled(true);
        return factory;
    }

    @Bean
    public ConsumerFactory<String, DomainEvent> domainEventConsumerFactory(MeterRegistry meterRegistry) {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "notification-group"); // Specific group for notifications
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");

        JsonDeserializer<DomainEvent> valueDeserializer =
            new JsonDeserializer<>(DomainEvent.class, objectMapper, false);
        valueDeserializer.addTrustedPackages("com.lockkiyajaye.events", "*");

        ErrorHandlingDeserializer<DomainEvent> errorHandlingDeserializer =
            new ErrorHandlingDeserializer<>(valueDeserializer);

        DefaultKafkaConsumerFactory<String, DomainEvent> factory = new DefaultKafkaConsumerFactory<>(
            props,
            new StringDeserializer(),
            errorHandlingDeserializer
        );
        factory.addListener(new MicrometerConsumerListener<>(meterRegistry));
        return factory;
    }

    @Bean(name = "domainEventKafkaListenerContainerFactory")
    public ConcurrentKafkaListenerContainerFactory<String, DomainEvent> domainEventKafkaListenerContainerFactory(
        ConsumerFactory<String, DomainEvent> domainEventConsumerFactory,
        DefaultErrorHandler errorHandler
    ) {
        ConcurrentKafkaListenerContainerFactory<String, DomainEvent> factory =
            new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(domainEventConsumerFactory);
        factory.setCommonErrorHandler(errorHandler);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL);
        factory.getContainerProperties().setObservationEnabled(true);
        return factory;
    }

    @Bean
    public DefaultErrorHandler errorHandler() {
        // No retries for poisoned messages, just log and move on
        DefaultErrorHandler handler = new DefaultErrorHandler(new FixedBackOff(0, 0));
        handler.addNotRetryableExceptions(DeserializationException.class);
        // Reduce log spam (defaults to ERROR + full stack trace)
        handler.setLogLevel(org.springframework.kafka.KafkaException.Level.WARN);
        return handler;
    }
}

