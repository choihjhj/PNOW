package com.pnow.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import javax.persistence.EntityNotFoundException;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pnow.config.auth.dto.CustomUserPrincipal;
import com.pnow.domain.Store;
import com.pnow.domain.Reservation.Reservation;
import com.pnow.domain.Reservation.ReservationStatus;
import com.pnow.domain.user.User;
import com.pnow.dto.ReservationAbleTimeDto;
import com.pnow.dto.ReservationDto;
import com.pnow.dto.ReservationRequestDto;
import com.pnow.event.ReservationEventDTO;
import com.pnow.repository.ReservationRepository;
import com.pnow.repository.StoreRepository;
import com.pnow.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@RequiredArgsConstructor
@Service
@Slf4j
public class ReservationService {
    // 예약 시간 간격
    private static final int RESERVATION_INTERVAL_MINUTES = 30;

    private final ReservationRepository reservationRepository;
    private final StoreRepository storeRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;
    //private final MailService mailService;

    /**
     * 예약상태 자동 갱신(WAITING->COMPLETE)
     */
    @Transactional
    public void updateUserReservationStatus(){

        LocalDate currentDate = LocalDate.now();
        LocalTime currentTime = LocalTime.now();

        // 현재 날짜, 시간으로 이전 예약 상태들을(WAITING) COMPLETE 처리
        reservationRepository.bulkUpdateReservationStatus(
                ReservationStatus.WAITING,
                ReservationStatus.COMPLETE,
                currentDate,
                currentTime
        );
    }

    /**
     * 선택한 날짜에 예약 가능 시간 목록 조회
     */
    @Transactional(readOnly = true)
    public List<ReservationAbleTimeDto> findReservationAbleTimeDTOList(Long storeId, LocalDate reservationDate) {

        Store store = findByIdOrThrow(storeRepository, storeId, "StoreId");
        LocalTime openingTime = store.getOpeningTime();
        LocalTime closingTime = store.getClosingTime();

        Set<LocalTime> reservedTimes = getReservedTimes(storeId, reservationDate); //예약날짜에 예약된 시간들 저장
        log.info("예약된 시간들({}개): {}", reservedTimes.size(), reservedTimes);
        return calculateAvailableTimes(openingTime, closingTime, reservedTimes,reservationDate); //예약날짜에 예약안 된 시간들 계산해서 저장
    }

    //예약날짜에 예약된 시간들 List -> Set 으로 저장
    private Set<LocalTime> getReservedTimes(Long storeId, LocalDate reservationDate){
    	Set<LocalTime> reservedTimes = new HashSet<>(reservationRepository.findReservedTimes(
    			storeId,
    			reservationDate,
    			ReservationStatus.WAITING));
    	return reservedTimes;
    }

    //예약 가능한 시간 계산
    private List<ReservationAbleTimeDto> calculateAvailableTimes(
            LocalTime openingTime,
            LocalTime closingTime,
            Set<LocalTime> reservedTimes,
            LocalDate reservationDate) {
        // 예약 가능한 시간을 저장할 List
        List<ReservationAbleTimeDto> availableTimes = new ArrayList<>();
        LocalTime startTime = openingTime; // 예약 가능한 시작시간을 오픈시간으로 초기화
        LocalTime currentTime = LocalTime.now();

        //예약날짜가 오늘날짜인데 오픈시간이후면 startTime(예약가능 시작시간) 변경
        if (reservationDate.isEqual(LocalDate.now()) && currentTime.isAfter(openingTime)) { //reservationDate.isEqual(LocalDate.now())만 하면 계속 현재시간부터 시작함
            int currentMinute = currentTime.getMinute();
            int currentHour = currentTime.getHour();

            // 현재 분이 0분~29분이면 예약 가능한 시간을 현재시:30 으로 설정
            // 현재 분이 30분~59분이면 예약 가능한 시간을 (현재시+1):00 으로 설정
            LocalTime adjustedStartTime = (currentMinute < 30)
                    ? LocalTime.of(currentHour, 30)
                    : LocalTime.of(currentHour + 1, 0);
            // 마감 시간 이후라면 예약 가능 없음
            if (adjustedStartTime.isBefore(closingTime)) {
                startTime = adjustedStartTime;
            } else {
                return Collections.emptyList();
            }
        }


        // 예약 가능한 시간을 계산하여 availableTimes에 추가
        while (startTime.isBefore(closingTime)) {
            if (!reservedTimes.contains(startTime)) { //HashSet contains로 List보다 더 시간복잡도  줄임 O(1)
                availableTimes.add(
                        new ReservationAbleTimeDto(startTime.format(DateTimeFormatter.ofPattern("HH:mm"))));
            }
            startTime = startTime.plusMinutes(RESERVATION_INTERVAL_MINUTES); // 다음 시간으로 이동
        }

        // 혹시라도 순서가 꼬이지 않게 정렬, DateTimeFormatter.ofPattern("HH:mm") 포멧이라 정렬 가능 "09:30" < "10:00"
        availableTimes.sort(Comparator.comparing(ReservationAbleTimeDto::getReservationTime));

        return availableTimes;
    }
    
    
    /**
     * 예약 추가
     * 
     * → save() 실행, publishEvent() 실행
     * → DB Transaction Commit 커밋 성공
     * → ReservationEventListener AFTER_COMMIT 실행
     * → MailService @Async 실행
     * → 이메일 발송(비동기 메일 발송 완료)
     *
     *
     */
    @Transactional
    public void makeReservation(ReservationRequestDto requestDTO, CustomUserPrincipal principalUser) {
    		Store store = storeRepository.getReferenceById(requestDTO.getStoreId());
    		User user = userRepository.getReferenceById(principalUser.getId());

    		//예약 저장
    		reservationRepository.save(requestDTO.toEntity(user, store));
    		
    		//예약 등록 이벤트 생성
            eventPublisher.publishEvent(
                    new ReservationEventDTO(
                            principalUser.getEmail(),
                            requestDTO, "추가"
                    )
            );

    }
    

    

    /**
     * 전달된 ReservationStatus status에 해당하는 회원의 예약 목록 조회(WAITING, COMPLETE)
     */
    @Transactional(readOnly = true)
    public List<ReservationDto> findReservation(CustomUserPrincipal principalUser, ReservationStatus status){
        log.info("예약목록조회 서비스 진입---");
        User user = findByIdOrThrow(userRepository, principalUser.getId(), "UserId");

        //user에 해당하는 예약 목록 조회
        List<Reservation> reservationList = reservationRepository.findAllByUserAndReservationStatusOrderByReservationDateAscReservationTimeAsc(user, status);

        log.info("예약목록조회 dto 직렬화 과정 시작점");
        return reservationList.stream().map(ReservationDto::fromEntity)
                .collect(Collectors.toList());

    }

    /**
     * 예약 취소
     */
    @Transactional
    public void cancelReservation(Long id, CustomUserPrincipal user){
        Reservation reservation = findByIdOrThrow(reservationRepository, id, "ReservationId");
        reservationRepository.delete(reservation);
        
     //예약 취소 이벤트 생성
        eventPublisher.publishEvent(
                new ReservationEventDTO(
                		user.getEmail(),
                		ReservationRequestDto.fromReservationEntity(reservation), "취소"
                )
        );
        
    }

    private <T> T findByIdOrThrow(JpaRepository<T, Long> repository, Long id, String entityName) {
        return repository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException(entityName + " not found : " + id));
    }


}
