// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

// Zandatsu - a GPU reinicia sem o jogo fechar: ver gpu_reset.cpp.
#pragma once

namespace swordman::gpu_reset {
// Liga o vigia (espera pelo primeiro frame).
void Start();
// A GPU travou ou falhou: o Renut deixa de submeter e o app volta ao launcher com o aviso.
void Trigger(const char* why);
bool Stopped();
}  // namespace swordman::gpu_reset
