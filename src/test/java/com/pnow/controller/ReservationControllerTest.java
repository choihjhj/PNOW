package com.pnow.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import com.pnow.config.auth.dto.CustomUserPrincipal;
import com.pnow.domain.user.Role;
import com.pnow.domain.user.User;
import com.pnow.dto.ReservationRequestDto;
import com.pnow.repository.ReservationRepository;
import com.pnow.service.ReservationService;

@SpringBootTest
class ReservationControllerTest {

	@Autowired
	ReservationService reservationService;

	@Autowired
	ReservationRepository reservationRepository;

	@Test
	@DisplayName("100개의 동시 예약 요청 중 하나만 성공한다")
	void 동시에_100개_예약하면_1개만_성공한다() throws InterruptedException {

		int threadCount = 100; // 동시에 예약을 요청할 스레드 개수

		ExecutorService executorService = Executors.newFixedThreadPool(threadCount); //100개 스레드풀 생성
		
		// 모든 스레드가 출발 준비를 마쳤는지 확인하는 카운터
		CountDownLatch readyLatch = new CountDownLatch(threadCount); 
		
		// 모든 스레드가 동시에 출발하도록 제어하는 신호
        // 처음에는 1이므로 스레드들이 대기한다.
		CountDownLatch startLatch = new CountDownLatch(1);
		
		// 모든 스레드의 작업이 끝났는지 확인하는 카운터
		CountDownLatch doneLatch = new CountDownLatch(threadCount);
		
		
		AtomicInteger successCount = new AtomicInteger();
		AtomicInteger failCount = new AtomicInteger();
		
		
		// 각 스레드에서 발생한 예외를 안전하게 저장하는 리스트
        // 여러 스레드가 동시에 접근하므로 CopyOnWriteArrayList 사용
		List<Throwable> exceptions = new CopyOnWriteArrayList<>();

		Long storeId = 53L;
		LocalDate date = LocalDate.now().plusDays(1);
		LocalTime time = LocalTime.of(18, 0);

		ReservationRequestDto requestDto =
				ReservationRequestDto.builder()
				.storeId(storeId)
				.storeName("테스트가게")
				.selectedDate(date)
				.selectedTime(time)
				.numberOfPeople(2)
				.build();

		// 테스트용 로그인 사용자
		User loginUser = new User("홍길동", "test@example.com", "pic.png", Role.USER);
		loginUser.setId(3L); 

		CustomUserPrincipal principal = new CustomUserPrincipal();
		principal.setId(loginUser.getId());
		principal.setName(loginUser.getName());
		principal.setEmail(loginUser.getEmail());
		principal.setPicture(loginUser.getPicture());
		principal.setAuthorities(List.of(new SimpleGrantedAuthority("ROLE_USER")));

		try {
			// given & when
			for (int i = 0; i < threadCount; i++) {

				executorService.submit(() -> {
					try {
						// 모든 스레드 준비 완료 신호
						// 1. 현재 스레드가 출발 준비를 마쳤음을 알림
                        // 모든 스레드가 준비될 때까지 대기하기 위한 과정
						readyLatch.countDown();

						// 출발 신호가 올 때까지 대기
						// 2. 모든 스레드가 준비될 때까지 대기
                        // startLatch가 0이 되면 동시에 다음 코드로 진행
						startLatch.await();
						
						// 3. 실제 예약 등록 서비스 실행
                        // 100개 스레드가 동일한 예약 정보를 요청한다.
						reservationService.makeReservation(requestDto,principal);
						
						// 예약 등록에 성공하면 성공 횟수 증가
						successCount.incrementAndGet();

					} catch (Exception e) {
						
						failCount.incrementAndGet(); // 예약 등록 중 예외가 발생하면 실패 횟수 증가
						exceptions.add(e); // 발생한 예외를 저장

					} finally {

						doneLatch.countDown(); // 성공 또는 실패 여부와 관계없이 해당 스레드의 작업이 끝났음을 알림
					}
				});
			}
			// 모든 스레드가 준비될 때까지 대기
			readyLatch.await();

			// 모든 스레드 동시 출발
			// 출발 신호 전달
            // 대기 중인 100개 스레드가 예약 요청을 시작한다.
			startLatch.countDown();

			// 모든 작업 완료 대기
			// 모든 스레드의 예약 요청이 끝날 때까지 대기
			doneLatch.await();

			// then
			assertThat(successCount.get()).isEqualTo(1); // 100개 요청 중 성공한 예약은 1건이어야 한다.
			assertThat(failCount.get()).isEqualTo(99); // 나머지 99개 요청은 실패해야 한다.

			// 실제 DB에 저장된 예약 건수 조회
			long count =
					reservationRepository.countByStore_IdAndReservationDateAndReservationTime(
							storeId,
							date,
							time
							);

			assertThat(count).isEqualTo(1); // DB에도 예약 데이터가 1건만 존재해야 한다.

			System.out.println("성공 건수: " + successCount.get());
			System.out.println("실패 건수: " + failCount.get());
			System.out.println("DB 저장 건수: " + count);

		} finally {
			executorService.shutdownNow();  // 테스트가 끝나면 스레드 풀 종료
		}
	}


}
