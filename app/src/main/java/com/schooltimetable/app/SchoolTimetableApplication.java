package com.schooltimetable.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(scanBasePackages = "com.schooltimetable")
@EntityScan("com.schooltimetable.persistence")
@EnableJpaRepositories("com.schooltimetable.persistence")
public class SchoolTimetableApplication {

  public static void main(String[] args) {
    SpringApplication.run(SchoolTimetableApplication.class, args);
  }
}
