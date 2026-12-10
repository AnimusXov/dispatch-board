package io.github.animusxov.dispatch;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class DispatchBoardApplication {

    public static void main(String[] args) {
        SpringApplication.run(DispatchBoardApplication.class, args);
    }
}
