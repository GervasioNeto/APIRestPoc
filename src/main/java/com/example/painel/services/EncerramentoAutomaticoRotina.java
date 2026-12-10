package com.example.painel.services;

import com.example.painel.exceptions.NegocioException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * BE-09 (LGPD): quem vai embora sem ninguém registrar ficaria com nome e CPF no banco para sempre e
 * continuaria na fila. Uma vez por dia, quem ainda está em AGUARDANDO_TRIAGEM, CHAMADO ou AGUARDANDO_CONSULTA
 * com chegada há mais de PACIENTE_ENCERRAMENTO_HORAS é encerrado como desistência pelo mesmo caminho da tela
 * (registrarDesistencia), que anonimiza o paciente e as chamadas do painel.
 */
@Component
public class EncerramentoAutomaticoRotina {

    private static final Logger log = LoggerFactory.getLogger(EncerramentoAutomaticoRotina.class);

    private final PacienteService pacienteService;
    private final Clock clock;
    private final long horasLimite;

    public EncerramentoAutomaticoRotina(PacienteService pacienteService, Clock clock,
                                        @Value("${pacientes.encerramento-automatico.horas:24}") long horasLimite) {
        this.pacienteService = pacienteService;
        this.clock = clock;
        this.horasLimite = horasLimite;
        if (horasLimite <= 0) {
            log.warn("PACIENTE_ENCERRAMENTO_HORAS={}: o encerramento automático de pacientes parados está desligado",
                    horasLimite);
        }
    }

    /** Roda todo dia (padrão 03:00, horário de Fortaleza). Devolve quantos pacientes foram encerrados. */
    @Scheduled(cron = "${pacientes.encerramento-automatico.cron:0 0 3 * * *}", zone = "America/Fortaleza")
    public int executar() {
        if (horasLimite <= 0) {
            return 0;
        }
        LocalDateTime limite = LocalDateTime.now(clock).minusHours(horasLimite);
        List<Long> parados = pacienteService.idsParadosComChegadaAntesDe(limite);

        int encerrados = 0;
        for (Long id : parados) {
            // Cada um na sua transação: um paciente com problema não impede os demais.
            try {
                pacienteService.registrarDesistencia(id);
                encerrados++;
            } catch (NegocioException e) {
                // Mudou de etapa entre a busca e o encerramento (ex.: finalizado agora): fica como está.
                log.info("Paciente {} não foi encerrado automaticamente: {}", id, e.getMessage());
            } catch (RuntimeException e) {
                log.error("Falha ao encerrar automaticamente o paciente {}", id, e);
            }
        }
        // Só contagem e ids no log: nada de nome ou CPF.
        log.info("Encerramento automático: {} de {} paciente(s) com chegada antes de {} encerrados como desistência",
                encerrados, parados.size(), limite);
        return encerrados;
    }
}
