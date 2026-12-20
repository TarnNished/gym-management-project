package com.muro_akhaladze.gym_task.dto.common;

/** Simple JSON body for operations that only report success, e.g. {"message":"Password changed successfully"}. */
public record MessageResponse(String message) {
}
