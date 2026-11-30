package com.pnow.event;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.pnow.service.MailService;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class ReservationEventListener {
	private final MailService mailService;

    /**
     * 예약 트랜잭션 커밋 성공 후 메일 발송
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void sendReservationMail(ReservationEventDTO event) {

        mailService.sendReservationConfirm(
                event.getEmail(),
                event.getRequestDTO(),
                event.getStatus()
        );
    }

}
