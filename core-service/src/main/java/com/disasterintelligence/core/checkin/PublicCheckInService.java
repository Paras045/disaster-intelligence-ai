package com.disasterintelligence.core.checkin;

import com.disasterintelligence.core.sos.SosRateLimiter;
import com.disasterintelligence.core.shelter.Shelter;
import com.disasterintelligence.core.shelter.ShelterRepository;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class PublicCheckInService {

    private final CheckInRepository checkIns;
    private final PublicCheckInLookupAttemptRepository lookupAttempts;
    private final ShelterRepository shelters;
    private final SosRateLimiter rateLimiter;
    private final int lookupLimitPerMinute;
    private final GeometryFactory geometryFactory =
            new GeometryFactory(new PrecisionModel(), 4326);

    public PublicCheckInService(
            CheckInRepository checkIns,
            PublicCheckInLookupAttemptRepository lookupAttempts,
            ShelterRepository shelters,
            SosRateLimiter rateLimiter,
            @Value("${public-check-in.lookup-per-phone-per-minute:5}")
            int lookupLimitPerMinute
    ) {
        this.checkIns = checkIns;
        this.lookupAttempts = lookupAttempts;
        this.shelters = shelters;
        this.rateLimiter = rateLimiter;
        this.lookupLimitPerMinute = lookupLimitPerMinute;
    }

    @Transactional
    public PublicCheckInResponse create(PublicCheckInRequest request) {
        UUID reference = UUID.randomUUID();
        String normalizedPhone = normalizePhone(request.phoneNumber());
        CheckIn checkIn = checkIns.save(new CheckIn(
                reference,
                referenceHash(reference, normalizedPhone),
                namePhoneHash(request.name(), normalizedPhone),
                geometryFactory.createPoint(new Coordinate(
                        request.lng().doubleValue(),
                        request.lat().doubleValue()
                )),
                null
        ));
        return PublicCheckInResponse.from(checkIn);
    }

    @Transactional(noRollbackFor = CheckInNotFoundException.class)
    public PublicCheckInLookupResponse lookup(
            PublicCheckInLookupRequest request,
            String remoteAddress
    ) {
        String normalizedPhone = normalizePhone(request.phoneNumber());
        String phoneHash = sha256(normalizedPhone);
        long retryAfter = rateLimiter.tryAcquire(
                "checkin-phone:" + phoneHash,
                lookupLimitPerMinute
        );
        if (retryAfter > 0) {
            throw new CheckInRateLimitExceededException(retryAfter);
        }

        CheckIn checkIn = request.referenceId() != null
                ? checkIns.findByPhoneReferenceHash(
                        referenceHash(request.referenceId(), normalizedPhone)
                ).orElse(null)
                : findByNameAndPhone(request.name(), normalizedPhone);
        lookupAttempts.save(new PublicCheckInLookupAttempt(
                phoneHash,
                sha256(remoteAddress == null ? "" : remoteAddress),
                checkIn != null,
                Instant.now()
        ));
        if (checkIn == null) {
            throw new CheckInNotFoundException();
        }
        String shelterName = null;
        if (checkIn.getShelterId() != null) {
            shelterName = shelters.findById(checkIn.getShelterId())
                    .map(Shelter::getName)
                    .orElse(null);
        }
        return new PublicCheckInLookupResponse(
                true,
                shelterName,
                checkIn.getCheckedInAt()
        );
    }

    private String normalizePhone(String phoneNumber) {
        return phoneNumber.replaceAll("[^0-9+]", "");
    }

    private String referenceHash(UUID reference, String phoneNumber) {
        return sha256(reference + ":" + phoneNumber);
    }

    private CheckIn findByNameAndPhone(String name, String phoneNumber) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return checkIns.findFirstByNamePhoneHashOrderByCheckedInAtDesc(
                namePhoneHash(name, phoneNumber)
        ).orElse(null);
    }

    private String namePhoneHash(String name, String phoneNumber) {
        return sha256(name.strip() + ":" + phoneNumber);
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
