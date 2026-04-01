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
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.support.serializer.JsonSerializer;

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
    public ProducerFactory<String, SeatReleasedEvent> seatReleasedProducerFactory() {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);

        return new DefaultKafkaProducerFactory<>(
            props,
            new StringSerializer(),
            new JsonSerializer<>(objectMapper)
        );
    }

    @Bean
    public KafkaTemplate<String, SeatReleasedEvent> seatReleasedKafkaTemplate(
        ProducerFactory<String, SeatReleasedEvent> seatReleasedProducerFactory
    ) {
        return new KafkaTemplate<>(seatReleasedProducerFactory);
    }

    @Bean
    public ProducerFactory<String, DomainEvent> domainEventProducerFactory() {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);

        return new DefaultKafkaProducerFactory<>(
            props,
            new StringSerializer(),
            new JsonSerializer<>(objectMapper)
        );
    }

    @Bean
    public KafkaTemplate<String, DomainEvent> domainEventKafkaTemplate(
        ProducerFactory<String, DomainEvent> domainEventProducerFactory
    ) {
        return new KafkaTemplate<>(domainEventProducerFactory);
    }

    @Bean
    public ConsumerFactory<String, SeatReleasedEvent> seatReleasedConsumerFactory() {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, consumerGroupId);
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");

        JsonDeserializer<SeatReleasedEvent> valueDeserializer =
            new JsonDeserializer<>(SeatReleasedEvent.class, objectMapper, false);
        valueDeserializer.addTrustedPackages("com.lockkiyajaye.dto", "*");

        return new DefaultKafkaConsumerFactory<>(
            props,
            new StringDeserializer(),
            valueDeserializer
        );
    }

    @Bean(name = "kafkaListenerContainerFactory")
    public ConcurrentKafkaListenerContainerFactory<String, SeatReleasedEvent> kafkaListenerContainerFactory(
        ConsumerFactory<String, SeatReleasedEvent> seatReleasedConsumerFactory
    ) {
        ConcurrentKafkaListenerContainerFactory<String, SeatReleasedEvent> factory =
            new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(seatReleasedConsumerFactory);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL);
        return factory;
    }
}

