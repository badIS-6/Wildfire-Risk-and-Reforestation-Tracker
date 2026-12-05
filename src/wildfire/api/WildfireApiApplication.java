package wildfire.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Separate web entry point. The original wildfire.Main console application is preserved. */
@SpringBootApplication
public class WildfireApiApplication {

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        SpringApplication.run(WildfireApiApplication.class, args);
    }
}
