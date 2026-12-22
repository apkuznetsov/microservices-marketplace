package kuznetsov.marketplace.core;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = {
        "kuznetsov.marketplace.core",
        "kuznetsov.marketplace.settings"})
public class App {

    public static void main(String[] args) {
        SpringApplication.run(App.class, args);
    }

}
