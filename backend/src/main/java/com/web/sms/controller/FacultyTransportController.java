package com.web.sms.controller;
import com.web.sms.service.FacultyTransportService;
import com.web.sms.dto.request.FacultyTransportRequest;
import com.web.sms.security.UserPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
@RestController
@RequestMapping({"/api/admin/faculty","/api/incharge/faculty"})
public class FacultyTransportController {
 private final FacultyTransportService service;
 public FacultyTransportController(FacultyTransportService s){service=s;}
 @GetMapping public Object list(@AuthenticationPrincipal UserPrincipal actor,@RequestParam(required=false) Long academicYearId){return service.list(actor,academicYearId);}
 @GetMapping("/options") public Object options(@AuthenticationPrincipal UserPrincipal actor,@RequestParam(required=false) Long academicYearId){return service.options(actor,academicYearId);}
 @GetMapping("/overview")
 public FacultyTransportService.Overview overview(@AuthenticationPrincipal UserPrincipal actor,
                                                  @RequestParam(required=false) Long academicYearId) {
  return service.overview(actor, academicYearId);
 }
 @PostMapping public Object create(@AuthenticationPrincipal UserPrincipal actor,@RequestParam Long academicYearId,@Valid @RequestBody FacultyTransportRequest request){return service.save(actor,null,academicYearId,request);}
 @PutMapping("/{id}") public Object edit(@AuthenticationPrincipal UserPrincipal actor,@PathVariable Long id,@RequestParam Long academicYearId,@Valid @RequestBody FacultyTransportRequest request){return service.save(actor,id,academicYearId,request);}
}
