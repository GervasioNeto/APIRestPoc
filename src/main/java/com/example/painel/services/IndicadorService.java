package com.example.painel.services;

import com.example.painel.dto.IndicadoresResponse;
import com.example.painel.dto.IndicadoresResponse.Detalhamento;
import com.example.painel.enums.ComportamentoSuicida;
import com.example.painel.enums.Risco;
import com.example.painel.enums.EscopoIndicadores;
import com.example.painel.enums.TipoAtendimento;
import com.example.painel.enums.TipoStatus;
import com.example.painel.exceptions.DadosInvalidosException;
import com.example.painel.repository.IndicadorRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class IndicadorService {
    // Etapas em que um paciente pode desistir (status antes da desistência).
    private static final List<TipoStatus> ETAPAS_DESISTENCIA =
            List.of(TipoStatus.AGUARDANDO_TRIAGEM, TipoStatus.CHAMADO, TipoStatus.AGUARDANDO_CONSULTA);

    private final IndicadorRepository repository;

    public IndicadorService(IndicadorRepository repository) {
        this.repository = repository;
    }

    /**
     * Filtra chegadaAt entre inicio e fim, ambos inclusivos, sem offset ou
     * período padrão. Datas iguais são válidas. Preserva os filtros individuais
     * de status do repository; não aplica filtro global de atendimentos encerrados.
     * Sem escopo explícito, consulta GERAL (exclui SAMU, inclui tipo nulo).
     */
    @Transactional(readOnly = true)
    public IndicadoresResponse consultarIndicadores(LocalDateTime inicio, LocalDateTime fim) {
        return consultarIndicadores(inicio, fim, EscopoIndicadores.GERAL);
    }

    @Transactional(readOnly = true)
    public IndicadoresResponse consultarIndicadores(LocalDateTime inicio, LocalDateTime fim, EscopoIndicadores escopo) {
        if (escopo == null) throw new DadosInvalidosException("escopo é obrigatório");
        boolean samu = escopo == EscopoIndicadores.SAMU;
        if (inicio == null || fim == null || inicio.isAfter(fim)) {
            throw new PeriodoInvalidoException();
        }
        long cadastrados = repository.countCadastrados(inicio, fim, samu);
        long classificados = repository.countClassificados(inicio, fim, samu);
        long atendidos = repository.countAtendidos(inicio, fim, samu);
        var tempos = repository.temposMedios(inicio, fim, samu);
        Map<Risco, Long> contagens = new EnumMap<>(Risco.class);
        for (Risco risco : Risco.values()) contagens.put(risco, 0L);
        for (var grupo : repository.contarPorRisco(inicio, fim, samu)) {
            if (grupo.getRisco() != null) contagens.put(grupo.getRisco(), zero(grupo.getTotal()));
        }
        Map<TipoStatus, Long> desistenciasPorEtapa = new EnumMap<>(TipoStatus.class);
        for (TipoStatus etapa : ETAPAS_DESISTENCIA) desistenciasPorEtapa.put(etapa, 0L);
        long totalDesistencias = 0;
        for (var grupo : repository.contarDesistenciasPorEtapa(inicio, fim, samu)) {
            totalDesistencias += zero(grupo.getTotal());
            if (grupo.getEtapa() != null) desistenciasPorEtapa.merge(grupo.getEtapa(), zero(grupo.getTotal()), Long::sum);
        }
        long totalRechamadas = repository.totalRechamadas(inicio, fim, samu);
        Map<Risco, Long> rechamadasPorRisco = porRisco(repository.somarRechamadasPorRisco(inicio, fim, samu));
        Map<Risco, Long> pacientesRechamadosPorRisco = porRisco(repository.contarPacientesRechamadosPorRisco(inicio, fim, samu));
        Map<ComportamentoSuicida, Long> comportamentoSuicida = new EnumMap<>(ComportamentoSuicida.class);
        for (ComportamentoSuicida opcao : ComportamentoSuicida.values()) comportamentoSuicida.put(opcao, 0L);
        long semAvaliacaoSuicida = 0;
        for (var grupo : repository.contarComportamentoSuicida(inicio, fim, samu)) {
            if (grupo.getComportamento() == null) semAvaliacaoSuicida += zero(grupo.getTotal());
            else comportamentoSuicida.put(grupo.getComportamento(), zero(grupo.getTotal()));
        }
        var medias = repository.tempoMedioEsperaPorRiscoETipo(inicio, fim, samu);
        var protocolos = repository.contarForaDoProtocoloPorRiscoETipo(inicio, fim, samu);
        List<Detalhamento> detalhes = new ArrayList<>();
        for (Risco risco : Risco.values()) {
            if (risco == Risco.NAO_CLASSIFICADO) continue;
            for (TipoAtendimento tipo : TipoAtendimento.values()) {
                Double media = medias.stream()
                        .filter(g -> risco.name().equals(g.getRisco()) && tipo.name().equals(g.getTipo()))
                        .findFirst().map(IndicadorRepository.TempoMedioPorRiscoTipo::getTempoMedioMinutos).orElse(null);
                var protocolo = protocolos.stream()
                        .filter(g -> risco.name().equals(g.getRisco()) && tipo.name().equals(g.getTipo()))
                        .findFirst().orElse(null);
                long total = protocolo == null ? 0 : zero(protocolo.getTotal());
                long fora = protocolo == null ? 0 : zero(protocolo.getForaDoPrazo());
                detalhes.add(new Detalhamento(risco, tipo, media, total, fora, percentual(fora, total)));
            }
        }
        return new IndicadoresResponse(
                cadastrados, classificados, atendidos,
                percentual(classificados, cadastrados), percentual(atendidos, cadastrados),
                tempos == null ? null : tempos.getAcolhimentoMinutos(),
                tempos == null ? null : tempos.getClassificacaoAteMedicoMinutos(),
                tempos == null ? null : tempos.getEntradaAteMedicoMinutos(),
                Collections.unmodifiableMap(contagens),
                totalDesistencias, Collections.unmodifiableMap(desistenciasPorEtapa),
                totalRechamadas, rechamadasPorRisco, pacientesRechamadosPorRisco, List.copyOf(detalhes),
                Collections.unmodifiableMap(comportamentoSuicida), semAvaliacaoSuicida);
    }

    // Todos os riscos presentes, com zero onde a query não trouxe grupo.
    private static Map<Risco, Long> porRisco(List<IndicadorRepository.RiscoContagem> grupos) {
        Map<Risco, Long> mapa = new EnumMap<>(Risco.class);
        for (Risco risco : Risco.values()) mapa.put(risco, 0L);
        for (var grupo : grupos) {
            if (grupo.getRisco() != null) mapa.put(grupo.getRisco(), zero(grupo.getTotal()));
        }
        return Collections.unmodifiableMap(mapa);
    }

    private static long zero(Long valor) { return valor == null ? 0L : valor; }

    private static BigDecimal percentual(long numerador, long denominador) {
        return denominador == 0 ? new BigDecimal("0.00") : BigDecimal.valueOf(numerador)
                .multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(denominador), 2, RoundingMode.HALF_UP);
    }

    public static class PeriodoInvalidoException extends DadosInvalidosException {
        public PeriodoInvalidoException() {
            super("inicio e fim são obrigatórios; inicio deve ser menor ou igual a fim");
        }
    }
}
