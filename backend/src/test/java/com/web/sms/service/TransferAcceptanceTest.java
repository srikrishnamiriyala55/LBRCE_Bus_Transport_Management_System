package com.web.sms.service;

import com.web.sms.entity.AcademicYear;
import com.web.sms.entity.Incharge;
import com.web.sms.entity.TransferRequest;
import com.web.sms.enums.TransferStatus;
import com.web.sms.exception.ForbiddenException;
import com.web.sms.repository.AcademicYearRepository;
import com.web.sms.repository.TransferRequestRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransferAcceptanceTest {
    @Mock AcademicYearRepository years;
    @Mock TransferRequestRepository requests;
    @InjectMocks TransferService service;

    @Test
    void onlyTheReceivingInchargeMayRepeatACompletedAcceptance() {
        AcademicYear year = new AcademicYear();
        year.setId(1L);
        Incharge receiving = new Incharge();
        receiving.setId(3L);
        TransferRequest request = new TransferRequest();
        request.setId(12L);
        request.setAcademicYear(year);
        request.setStatus(TransferStatus.TRANSFER_COMPLETED);
        request.setNewIncharge(receiving);
        when(years.lockActiveYear()).thenReturn(Optional.of(year));
        when(requests.findByIdForUpdate(12L)).thenReturn(Optional.of(request));

        assertThrows(ForbiddenException.class, () -> service.acceptTransfer(12L, 2L, "other"));
        assertEquals(TransferStatus.TRANSFER_COMPLETED, service.acceptTransfer(12L, 3L, "receiving").getStatus());
        verify(requests, never()).save(any());
    }
}
