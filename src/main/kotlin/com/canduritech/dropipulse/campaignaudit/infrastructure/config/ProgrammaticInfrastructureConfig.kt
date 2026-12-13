package com.canduritech.dropipulse.campaignaudit.infrastructure.config

import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.common.serialization.StringDeserializer
import org.apache.kafka.common.serialization.StringSerializer
import org.springframework.boot.jdbc.DataSourceBuilder
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.redis.connection.RedisStandaloneConfiguration
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory
import org.springframework.kafka.core.ConsumerFactory
import org.springframework.kafka.core.DefaultKafkaConsumerFactory
import org.springframework.kafka.core.DefaultKafkaProducerFactory
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.kafka.core.ProducerFactory
import org.springframework.orm.jpa.JpaTransactionManager
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter
import org.springframework.transaction.PlatformTransactionManager
import java.util.Properties
import javax.sql.DataSource

@Configuration
class ProgrammaticInfrastructureConfig {

    @Bean
    fun dataSource(): DataSource {
        val url = envOrDefault("SPRING_DATASOURCE_URL", "jdbc:postgresql://localhost:5432/dropi_pulse_db")
        val username = envOrDefault("SPRING_DATASOURCE_USERNAME", "postgres")
        val password = System.getenv("SPRING_DATASOURCE_PASSWORD") ?: ""

        return DataSourceBuilder.create()
            .driverClassName("org.postgresql.Driver")
            .url(url)
            .username(username)
            .password(password)
            .build()
    }

    @Bean
    fun entityManagerFactory(dataSource: DataSource): LocalContainerEntityManagerFactoryBean {
        val vendorAdapter = HibernateJpaVendorAdapter().apply {
            setGenerateDdl(false)
            setShowSql(false)
        }
        val jpaProps = Properties().apply {
            setProperty("hibernate.hbm2ddl.auto", envOrDefault("SPRING_JPA_HIBERNATE_DDL_AUTO", "validate"))
            setProperty("hibernate.jdbc.time_zone", "UTC")
        }
        return LocalContainerEntityManagerFactoryBean().apply {
            this.dataSource = dataSource
            setPackagesToScan("com.canduritech.dropipulse.campaignaudit.infrastructure.persistence")
            jpaVendorAdapter = vendorAdapter
            setJpaProperties(jpaProps)
        }
    }

    @Bean
    fun transactionManager(entityManagerFactory: LocalContainerEntityManagerFactoryBean): PlatformTransactionManager =
        JpaTransactionManager(entityManagerFactory.`object`!!)

    @Bean
    fun redisConnectionFactory(): LettuceConnectionFactory {
        val host = envOrDefault("REDIS_HOST", "localhost")
        val port = envOrDefault("REDIS_PORT", "6379").toIntOrNull() ?: 6379
        return LettuceConnectionFactory(RedisStandaloneConfiguration(host, port))
    }

    @Bean
    fun stringRedisTemplate(connectionFactory: LettuceConnectionFactory): StringRedisTemplate =
        StringRedisTemplate(connectionFactory)

    @Bean
    fun kafkaProducerFactory(): ProducerFactory<String, String> {
        val brokers = envOrDefault("KAFKA_BOOTSTRAP_SERVERS", "localhost:9092")
        val configs = mapOf(
            ProducerConfig.BOOTSTRAP_SERVERS_CONFIG to brokers,
            ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG to StringSerializer::class.java,
            ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG to StringSerializer::class.java,
            ProducerConfig.ACKS_CONFIG to "all",
            ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG to true,
            ProducerConfig.RETRIES_CONFIG to 3
        )
        return DefaultKafkaProducerFactory(configs)
    }

    @Bean
    fun kafkaTemplate(producerFactory: ProducerFactory<String, String>): KafkaTemplate<String, String> =
        KafkaTemplate(producerFactory)

    @Bean
    fun kafkaConsumerFactory(): ConsumerFactory<String, String> {
        val brokers = envOrDefault("KAFKA_BOOTSTRAP_SERVERS", "localhost:9092")
        val groupId = envOrDefault("KAFKA_CONSUMER_GROUP_ID", "dropi-pulse-audit-workers")
        val configs = mapOf(
            ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG to brokers,
            ConsumerConfig.GROUP_ID_CONFIG to groupId,
            ConsumerConfig.AUTO_OFFSET_RESET_CONFIG to "earliest",
            ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG to false,
            ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG to StringDeserializer::class.java,
            ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG to StringDeserializer::class.java
        )
        return DefaultKafkaConsumerFactory(configs)
    }

    @Bean
    fun kafkaListenerContainerFactory(
        consumerFactory: ConsumerFactory<String, String>
    ): ConcurrentKafkaListenerContainerFactory<String, String> =
        ConcurrentKafkaListenerContainerFactory<String, String>().apply {
            setConsumerFactory(consumerFactory)
        }

    private fun envOrDefault(key: String, defaultValue: String): String =
        System.getenv(key)?.takeIf { it.isNotBlank() } ?: defaultValue
}
