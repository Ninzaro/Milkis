package `in`.saajhakhata.api

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.scheduling.annotation.EnableScheduling

@EnableScheduling
@SpringBootApplication(
    scanBasePackages = ["in.saajhakhata"]
)
class SaajhaKhataApiApplication

fun main(args: Array<String>) {
    runApplication<SaajhaKhataApiApplication>(*args)
}
