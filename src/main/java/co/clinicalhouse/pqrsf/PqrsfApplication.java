package co.clinicalhouse.pqrsf;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableAsync
@EnableScheduling
public class PqrsfApplication {

    public static void main(String[] args) {
        SpringApplication.run(PqrsfApplication.class, args);
    }
}
