package dev.yefymovych.ledger.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import dev.yefymovych.ledger.domain.Transfer;

public interface TransferRepository extends JpaRepository<Transfer, Long> {

    Optional<Transfer> findByIdempotencyKey(String idempotencyKey);
}
