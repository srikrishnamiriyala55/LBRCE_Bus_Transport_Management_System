package com.web.sms.service;
import com.web.sms.dto.response.*;
import com.web.sms.entity.*;
import com.web.sms.enums.*;
import com.web.sms.repository.*;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;

@Service
public class InchargeOperationsService {
    @org.springframework.beans.factory.annotation.Autowired
    private DashboardReadService dashboardReads;
    @org.springframework.beans.factory.annotation.Autowired
    private TransportReadService reads;
    @org.springframework.beans.factory.annotation.Autowired
    private com.web.sms.service.BusCapacityService capacity;

 private final TransportAllocationRepository allocations; private final FeeRepository fees; private final BusPassRepository passes; private final BusApplicationRepository applications; private final TransferRequestRepository transfers; private final BoardingPointsRepository points;
 public InchargeOperationsService(TransportAllocationRepository a,FeeRepository f,BusPassRepository p,BusApplicationRepository apps,TransferRequestRepository t,BoardingPointsRepository bp){allocations=a;fees=f;passes=p;applications=apps;transfers=t;points=bp;}
 public DashboardResponse dashboard(Bus bus){
        return dashboardReads.incharge(bus);
    }
 public BusResponse bus(Bus b){return capacity.response(b);}
 public Page<InchargeStudentResponse> students(Bus bus,String search,String branch,Integer year,Long point,String payment,String pass,Pageable pageable){return students(bus,search,branch,year,point,payment,pass,null,pageable);}
 public Page<InchargeStudentResponse> students(Bus bus,String search,String branch,Integer year,Long point,String payment,String pass,Long academicYearId,Pageable pageable){var rows=reads.inchargeStudents(bus.getId(),academicYearId,search,blank(branch),year,point,blank(payment),blank(pass));
 if(pageable.isUnpaged())return new PageImpl<>(rows);
 int first=(int)Math.min(pageable.getOffset(),rows.size());return new PageImpl<>(rows.subList(first,Math.min(first+pageable.getPageSize(),rows.size())),pageable,rows.size());}

 private String blank(String s){return s==null||s.isBlank()?null:s.trim();}
}
