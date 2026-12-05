package com.sheetreport.job;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobRepository extends JpaRepository<Job, UUID> {
    Optional<Job> findById(UUID id);
    List<Job> findByStatusOrderByCreatedAtAsc(String status);
}