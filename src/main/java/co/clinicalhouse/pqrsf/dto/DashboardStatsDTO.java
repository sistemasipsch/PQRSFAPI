package co.clinicalhouse.pqrsf.dto;

public class DashboardStatsDTO {
    private long total;
    private long radicados;
    private long revisados;
    private long enProceso;
    private long solucionados;
    // Pendientes según el color del indicador (SlaPolicy.urgencia)
    private long verde;
    private long amarillo;
    private long rojo;
    private long nuevas; // radicadas que nadie ha revisado y aún no vencen

    public DashboardStatsDTO() {}

    public DashboardStatsDTO(long total, long radicados, long revisados, long enProceso, long solucionados) {
        this.total = total;
        this.radicados = radicados;
        this.revisados = revisados;
        this.enProceso = enProceso;
        this.solucionados = solucionados;
    }

    public long getVerde() { return verde; }
    public void setVerde(long verde) { this.verde = verde; }

    public long getAmarillo() { return amarillo; }
    public void setAmarillo(long amarillo) { this.amarillo = amarillo; }

    public long getRojo() { return rojo; }
    public void setRojo(long rojo) { this.rojo = rojo; }

    public long getNuevas() { return nuevas; }
    public void setNuevas(long nuevas) { this.nuevas = nuevas; }

    public long getTotal() { return total; }
    public void setTotal(long total) { this.total = total; }

    public long getRadicados() { return radicados; }
    public void setRadicados(long radicados) { this.radicados = radicados; }

    public long getRevisados() { return revisados; }
    public void setRevisados(long revisados) { this.revisados = revisados; }

    public long getEnProceso() { return enProceso; }
    public void setEnProceso(long enProceso) { this.enProceso = enProceso; }

    public long getSolucionados() { return solucionados; }
    public void setSolucionados(long solucionados) { this.solucionados = solucionados; }
}
