package br.ufs.dcomp.collina.model.financeiro;

import br.ufs.dcomp.collina.model.auth.Usuario;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter 
@Setter 
@AllArgsConstructor 
@NoArgsConstructor 
@Entity 
@Table(name = "tb_solicitacao_gasto")
public class SolicitacaoGasto {

    @Id 
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String descricao;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal valor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PrioridadeGastoEnum prioridade;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatusSolicitacaoGastoEnum status = StatusSolicitacaoGastoEnum.PENDENTE;

    @Column(nullable = false)
    private LocalDateTime dataSolicitacao;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    public Long getUsuarioId() {
        return usuario != null && usuario.getId() != null ? usuario.getId().longValue() : null;
    }

    public void efetivar() {
        this.status = StatusSolicitacaoGastoEnum.EFETIVADA;
    }

    public boolean estaPendente() {
        return status == StatusSolicitacaoGastoEnum.PENDENTE;
    }
}
