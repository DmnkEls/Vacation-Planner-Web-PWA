package com.dmnkels.vacationplanner.notifications.infrastructure.push;

import com.dmnkels.vacationplanner.notifications.domain.PushKeyRepository;
import com.dmnkels.vacationplanner.notifications.domain.PushKeys;
import com.dmnkels.vacationplanner.notifications.infrastructure.persistence.PushKeyEntity;
import com.dmnkels.vacationplanner.notifications.infrastructure.persistence.PushKeyJpaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.time.Instant;

/**
 * Anwendungsschlüssel für Web Push: werden beim ersten Zugriff erzeugt und in {@code notifications.push_keys}
 * gespeichert. Starten zwei Instanzen gleichzeitig, gewinnt eine – die andere liest danach die gespeicherten Schlüssel.
 * Die Schlüssel gehören zum Datenbestand (Backup einschließen); ein neuer Schlüssel heißt, dass sich alle Geräte
 * neu anmelden müssen.
 */
@Repository
@Transactional
public class PushKeyRepositoryImpl implements PushKeyRepository {

    private static final Logger log = LoggerFactory.getLogger(PushKeyRepositoryImpl.class);

    private final PushKeyJpaRepository jpa;

    public PushKeyRepositoryImpl(PushKeyJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public PushKeys getOrCreate() {
        return jpa.findById(PushKeyEntity.SINGLETON_ID).map(PushKeyRepositoryImpl::toDomain).orElseGet(this::create);
    }

    private PushKeys create() {
        KeyPair pair = EcKeys.generate();
        String publicKey = EcKeys.base64Url(EcKeys.toUncompressed((ECPublicKey) pair.getPublic()));
        String privateKey = EcKeys.base64Url(EcKeys.toRaw((ECPrivateKey) pair.getPrivate()));
        try {
            return toDomain(jpa.saveAndFlush(new PushKeyEntity(PushKeyEntity.SINGLETON_ID, publicKey, privateKey, Instant.now())));
        } catch (DataIntegrityViolationException race) {
            log.info("[PUSH] Anwendungsschlüssel wurde parallel angelegt – verwende den gespeicherten.");
            return jpa.findById(PushKeyEntity.SINGLETON_ID).map(PushKeyRepositoryImpl::toDomain)
                    .orElseThrow(() -> race);
        }
    }

    private static PushKeys toDomain(PushKeyEntity e) {
        return new PushKeys(e.getPublicKey(), e.getPrivateKey());
    }
}
