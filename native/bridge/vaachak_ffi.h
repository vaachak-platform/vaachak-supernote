#ifndef VAACHAK_FFI_H
#define VAACHAK_FFI_H
#include <stddef.h>
#include <stdint.h>

#define VAACHAK_MAX_STROKE_INTS 18000
int32_t vaachak_contract_version(void);
int32_t vaachak_page_bytes(int32_t width, int32_t height);
/* values must be aligned, initialized, and remain immutable through this call. */
int32_t vaachak_validate_stroke(const int32_t *values, size_t length);
#endif
