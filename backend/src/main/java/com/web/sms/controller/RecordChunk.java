package com.web.sms.controller;

import com.web.sms.service.TransportReadService;
import org.springframework.http.ResponseEntity;
import java.util.List;

final class RecordChunk {
    private RecordChunk() {}

    static <T> ResponseEntity<List<T>> response(List<T> rows, Long offset) {
        if (offset == null || rows.size() <= TransportReadService.CHUNK_SIZE) return ResponseEntity.ok(rows);
        int size = TransportReadService.CHUNK_SIZE;
        return ResponseEntity.ok().header("X-Next-Offset", Long.toString(offset + size)).body(rows.subList(0, size));
    }
}
