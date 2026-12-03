package com.example.painel.services;

import com.example.painel.dto.HistoricoChamadaResponse;
import com.example.painel.entinty.Consultorio;
import com.example.painel.entinty.Paciente;
import com.example.painel.entinty.ProtocoloTempo;
import com.example.painel.enums.ComportamentoSuicida;
import com.example.painel.enums.Risco;
import com.example.painel.enums.TipoAtendimento;
import com.example.painel.enums.TipoStatus;
import com.example.painel.repository.ConsultorioRepository;
import com.example.painel.repository.PacienteRepository;
import com.example.painel.repository.ProtocoloTempoRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.example.painel.exceptions.ConflitoDeEtapaException;
import com.example.painel.exceptions.RecursoNaoEncontradoException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class PacienteService {

    private static final String NOME_ANONIMO = "Paciente Anônimo";

    @Autowired
    private PacienteRepository pacienteRepository;

    @Autowired
    private ConsultorioRepository consultorioRepository;

    @Autowired
    private ChamadaPainelService chamadaPainelService;

    @Autowired
    private ProtocoloTempoRepository protocoloTempoRepository;

    // CRUD Básico
    public List<Paciente> listarTodos() {
        return pacienteRepository.findAll();
    }

    public Paciente buscarPorId(Long id) {
        return pacienteRepository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Paciente não encontrado com o ID: " + id));
    }

    @Transactional
    public Paciente criar(Paciente paciente) {
        paciente.setStatus(TipoStatus.AGUARDANDO_TRIAGEM);
        paciente.setChegadaAt(LocalDateTime.now());
        return pacienteRepository.save(paciente);
    }

    @Transactional
    public void deletar(Long id) {
        Paciente p = buscarPorId(id);
        anonimizar(p);
        pacienteRepository.save(p);
    }

    // Regras de Negócio Específicas
    public List<Paciente> listarAguardandoTriagem() {
        return pacienteRepository.findAll().stream()
                .filter(p -> p.getRisco() == null
                        && p.getStatus() != TipoStatus.FINALIZADO
                        && p.getStatus() != TipoStatus.DESISTENCIA)
                .collect(Collectors.toList());
    }

    @Transactional
    public Paciente classificar(Long id, Paciente dados) {
        Paciente p = buscarPorId(id);
        p.setRisco(dados.getRisco());
        p.setTipo(dados.getTipo());
        p.setTriageNotes(dados.getTriageNotes());
        p.setClassifiedAt(LocalDateTime.now());
        p.setStatus(TipoStatus.AGUARDANDO_CONSULTA);
        return pacienteRepository.save(p);
    }

    public List<Paciente> listarFilaMedica() {
        List<Paciente> fila = pacienteRepository.buscarFilaDeEsperaOrdenada();
        if (fila.isEmpty()) {
            return fila;
        }

        // Carrega o protocolo uma vez por requisição (evita N+1)
        Map<ChaveProtocolo, Integer> tempoMaximoPorRiscoETipo = protocoloTempoRepository.findAll().stream()
                .filter(pt -> pt.getTempoMaximoMinutos() != null)
                .collect(Collectors.toMap(
                        pt -> new ChaveProtocolo(pt.getRisco(), pt.getTipo()),
                        ProtocoloTempo::getTempoMaximoMinutos,
                        (primeiro, segundo) -> primeiro));

        fila.forEach(p -> p.setPrazoAtendimentoAt(calcularPrazoAtendimento(p, tempoMaximoPorRiscoETipo)));
        return fila;
    }

    // Só informa o prazo; a comparação com o horário atual (atraso) fica no front
    private LocalDateTime calcularPrazoAtendimento(Paciente p, Map<ChaveProtocolo, Integer> tempoMaximoPorRiscoETipo) {
        if (p.getClassifiedAt() == null) {
            return null;
        }

        Integer tempoMaximo = tempoMaximoPorRiscoETipo.get(new ChaveProtocolo(p.getRisco(), p.getTipo()));
        if (tempoMaximo == null) {
            return null;
        }

        return p.getClassifiedAt().plusMinutes(tempoMaximo);
    }

    private record ChaveProtocolo(Risco risco, TipoAtendimento tipo) {}

    @Transactional
    public Paciente chamarParaTriagem(Long id) {
        Paciente p = buscarPorId(id);

        p.setStatus(TipoStatus.CHAMADO);

        if (p.getChamadaTriagemAt() == null) {
            p.setChamadaTriagemAt(LocalDateTime.now());
        }

        Paciente salvo = pacienteRepository.save(p);
        chamadaPainelService.registrarChamadaTriagem(salvo);

        return salvo;
    }

    @Transactional
    public Paciente chamarParaConsultorio(Long id, Long consultorioId) {
        Consultorio c = consultorioRepository.findById(consultorioId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Consultório não encontrado com o ID: " + consultorioId));

        // Dois médicos podem clicar quase juntos: só o primeiro reserva o paciente; o segundo recebe 409.
        if (pacienteRepository.reservarParaConsultorio(id, c) == 0) {
            Paciente atual = buscarPorId(id);
            String quem = atual.getConsultorio() != null && atual.getConsultorio().getNumero() != null
                    ? "pelo Consultório " + atual.getConsultorio().getNumero()
                    : "por outro consultório";
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Paciente já foi chamado " + quem);
        }

        Paciente p = buscarPorId(id);
        p.setConsultorio(c);
        p.setStatus(TipoStatus.CHAMADO);

        if (p.getChamadaConsultorioAt() == null) {
            p.setChamadaConsultorioAt(LocalDateTime.now());
        }

        Paciente salvo = pacienteRepository.save(p);
        chamadaPainelService.registrarChamadaConsultorio(salvo, c);

        return salvo;
    }

    // A avaliação de ideação/tentativa de suicídio é obrigatória para finalizar. Ela sobrevive à
    // anonimização (que só remove nome, CPF e notas) porque alimenta os indicadores.
    // riscoReclassificado (opcional): a cor do médico vira a cor final do paciente.
    @Transactional
    public void finalizarAtendimento(Long id, ComportamentoSuicida comportamentoSuicida, Risco riscoReclassificado) {
        if (comportamentoSuicida == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "comportamentoSuicida é obrigatório para finalizar a consulta");
        }

        Paciente p = buscarPorId(id);
        if (riscoReclassificado != null && riscoReclassificado != p.getRisco()) {
            reclassificarPeloMedico(p, riscoReclassificado);
        }
        p.setStatus(TipoStatus.FINALIZADO);
        p.setAtendimentoFinalizadoAt(LocalDateTime.now());
        p.setComportamentoSuicida(comportamentoSuicida);
        anonimizar(p);
        pacienteRepository.save(p);
        chamadaPainelService.anonimizarChamadasDoPaciente(p.getId(), NOME_ANONIMO);
    }

    // "risco" é a cor final (é ela que os indicadores contam); a da enfermagem fica em riscoTriagem.
    // Só aceita cores que o protocolo define para o tipo do paciente, como na triagem.
    private void reclassificarPeloMedico(Paciente p, Risco novoRisco) {
        boolean existeNoProtocolo = protocoloTempoRepository.findByRiscoAndTipo(novoRisco, p.getTipo())
                .filter(pt -> pt.getTempoMaximoMinutos() != null)
                .isPresent();
        if (!existeNoProtocolo) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A cor " + novoRisco + " não existe no protocolo para o atendimento " + p.getTipo());
        }

        if (p.getRiscoTriagem() == null) {
            p.setRiscoTriagem(p.getRisco());
        }
        p.setRisco(novoRisco);
    }

    @Transactional
    public void registrarDesistencia(Long id) {
        Paciente p = buscarPorId(id);
        p.setEtapaDesistencia(p.getStatus());
        p.setStatus(TipoStatus.DESISTENCIA);
        p.setAtendimentoFinalizadoAt(LocalDateTime.now());
        anonimizar(p);
        pacienteRepository.save(p);
        chamadaPainelService.anonimizarChamadasDoPaciente(p.getId(), NOME_ANONIMO);
    }


    @Transactional
    public Paciente rechamarTriagem(Long id) {
        Paciente p = buscarPorId(id);

        if (p.getChamadaTriagemAt() == null || p.getStatus() != TipoStatus.CHAMADO
                || p.getRisco() != null || p.getConsultorio() != null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Paciente não está aguardando triagem após chamada");
        }

        p.setRechamadasTriagemCount(
                (p.getRechamadasTriagemCount() == null ? 0 : p.getRechamadasTriagemCount()) + 1);

        Paciente salvo = pacienteRepository.save(p);
        chamadaPainelService.registrarChamadaTriagem(salvo);
        return salvo;
    }

    @Transactional
    public Paciente rechamarPaciente(Long id) {
        Paciente p = buscarPorId(id);

        if (p.getConsultorio() == null) {
            throw new ConflitoDeEtapaException("Paciente não está em atendimento: só dá para rechamar quem já foi chamado para um consultório");
        }

        // NÃO remove da consulta
        // Apenas dispara novo chamado
        p.setStatus(TipoStatus.CHAMADO);
        p.setRechamadasConsultorioCount(
                (p.getRechamadasConsultorioCount() == null ? 0 : p.getRechamadasConsultorioCount()) + 1);

        Paciente salvo = pacienteRepository.save(p);
        chamadaPainelService.registrarChamadaConsultorio(salvo, salvo.getConsultorio());

        return salvo;
    }


    public List<HistoricoChamadaResponse> listarHistoricoChamadas(Long id) {
        if (!pacienteRepository.existsById(id)) {
            throw new RecursoNaoEncontradoException("Paciente não encontrado com o ID: " + id);
        }

        return chamadaPainelService.listarHistoricoDoPaciente(id);
    }

    @Transactional
    public Paciente recolocarNaFila(Long id) {
        Paciente p = buscarPorId(id);

        p.setConsultorio(null);
        p.setStatus(TipoStatus.AGUARDANDO_CONSULTA);

        return pacienteRepository.save(p);
    }

    private void anonimizar(Paciente p) {
        p.setNome(NOME_ANONIMO);
        p.setCpf("000.000.000-00");
        p.setTriageNotes(null);
    }
}
