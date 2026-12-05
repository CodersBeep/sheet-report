package com.sheetreport;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@org.springframework.scheduling.annotation.EnableScheduling
@SpringBootApplication
public class SheetReportApiApplication {
    public static void main(String[] args) {
        SpringApplication.run(SheetReportApiApplication.class, args);
    }
}
