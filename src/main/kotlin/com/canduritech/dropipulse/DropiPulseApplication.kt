package com.canduritech.dropipulse

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.kafka.annotation.EnableKafka

@EnableKafka
@SpringBootApplication
class DropiPulseApplication

fun main(args: Array<String>) {
    runApplication<DropiPulseApplication>(*args)
}
