package com.dmnkels.vacationplanner;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * App-Root. Liegt im Basis-Package, sodass @SpringBootApplication alle Module
 * (common, trips, …) automatisch scannt (Komponenten, Entities, Repositories).
 */
@SpringBootApplication
public class VacationPlannerApplication {

    public static void main(String[] args) {
        SpringApplication.run(VacationPlannerApplication.class, args);
    }
}
