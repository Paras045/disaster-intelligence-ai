package com.disasterintelligence.core.checkin;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CheckInRepository extends JpaRepository<CheckIn, UUID> {

    Optional<CheckIn> findByPhoneReferenceHash(String phoneReferenceHash);

    Optional<CheckIn> findFirstByNamePhoneHashOrderByCheckedInAtDesc(String namePhoneHash);
}
