package com.pnow.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.pnow.config.auth.dto.CustomUserPrincipal;
import com.pnow.domain.user.Role;
import com.pnow.domain.user.User;
import com.pnow.dto.ReservationRequestDto;
import com.pnow.repository.ReservationRepository;
import com.pnow.service.MailService;
import com.pnow.service.ReservationService;

@SpringBootTest
class ReservationMailEventTest {

	@Autowired
	private ReservationService reservationService;

	@Autowired
	private ReservationRepository reservationRepository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	// 실제 메일 발송을 방지하고 메서드 호출 여부만 검증
	@MockBean
	private MailService mailService;

	private CustomUserPrincipal principal;

	private Long storeId = 53L;

	@BeforeEach
	void setUp() {

		User loginUser = new User(
				"테스트",
				"test@example.com",
				"pic.png",
				Role.USER
				);
		loginUser.setId(3L);

		principal = new CustomUserPrincipal();
		principal.setId(loginUser.getId());
		principal.setName(loginUser.getName());
		principal.setEmail(loginUser.getEmail());
		principal.setPicture(loginUser.getPicture());
		principal.setAuthorities(
				List.of(new SimpleGrantedAuthority("ROLE_USER"))
				);

		// 테스트 간 Mock 호출 기록 초기화
		reset(mailService);
	}

	private ReservationRequestDto createRequest(LocalDate date) {

		return ReservationRequestDto.builder()
				.storeId(storeId)
				.storeName("테스트가게")
				.selectedDate(date)
				.selectedTime(LocalTime.of(18, 0))
				.numberOfPeople(2)
				.build();
	}

	/*
	 * 1. 예약 성공 시 커밋 이후 메일 발송
	 */
	@Test
	@DisplayName("예약 트랜잭션 커밋 성공 시 메일이 발송된다")
	void 예약_성공시_메일_발송() {

		// given
		LocalDate date = LocalDate.now().plusDays(20);
		ReservationRequestDto request = createRequest(date);

		// when
		reservationService.makeReservation(request, principal);

		// then
		long count =
				reservationRepository.countByStore_IdAndReservationDateAndReservationTime(
						storeId,
						date,
						LocalTime.of(18, 0)
						);

		assertThat(count).isEqualTo(1);

		// 트랜잭션 커밋 이후 메일 발송 메서드 호출 검증
		verify(mailService, times(1))
		.sendReservationConfirm(
				"test@example.com",
				request,
				"추가"
				);
	}
	
	/*
     * 2. UNIQUE 제약조건 위반 시 메일 미발송
     */
    @Test
    @DisplayName("중복 예약으로 트랜잭션이 실패하면 메일이 발송되지 않는다")
    void 중복_예약시_메일_미발송() {

        // given
        LocalDate date = LocalDate.now().plusDays(21);
        ReservationRequestDto request = createRequest(date);

        // 첫 번째 예약 성공
        reservationService.makeReservation(request, principal);

        // 첫 번째 예약의 메일 호출 기록 초기화
        reset(mailService);

        // when & then
        assertThatThrownBy(() ->
                reservationService.makeReservation(request, principal)
        ).isInstanceOf(DataIntegrityViolationException.class);

        // DB에는 예약이 하나만 존재해야 한다.
        long count =
                reservationRepository.countByStore_IdAndReservationDateAndReservationTime(
                        storeId,
                        date,
                        LocalTime.of(18, 0)
                );

        assertThat(count).isEqualTo(1);

        // 두 번째 예약은 커밋되지 않았으므로 메일이 발송되지 않아야 한다.
        verifyNoInteractions(mailService);
    }

    /*
     * 3. 트랜잭션 롤백 시 메일 미발송
     */
    @Test
    @DisplayName("트랜잭션 롤백 시 메일이 발송되지 않는다")
    void 예약_트랜잭션_롤백시_메일_미발송() {

        // given
        LocalDate date = LocalDate.now().plusDays(22);
        ReservationRequestDto request = createRequest(date);

        TransactionTemplate transactionTemplate =
                new TransactionTemplate(transactionManager);

        // when
        transactionTemplate.execute(status -> {

            // 예약 등록 및 이벤트 발행
            reservationService.makeReservation(request, principal);

            // 강제로 트랜잭션 롤백
            status.setRollbackOnly();

            return null;
        });

        // then
        long count =
                reservationRepository.countByStore_IdAndReservationDateAndReservationTime(
                        storeId,
                        date,
                        LocalTime.of(18, 0)
                );

        // DB에 예약 데이터가 존재하지 않아야 한다.
        assertThat(count).isEqualTo(0);

        // 트랜잭션이 롤백되었으므로 메일이 발송되지 않아야 한다.
        verifyNoInteractions(mailService);
    }



}
