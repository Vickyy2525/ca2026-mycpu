// SPDX-License-Identifier: MIT
// MyCPU is freely redistributable under the MIT License. See the file
// "LICENSE" for information on usage and redistribution of this file.

package mycpu.soc

import chisel3._
import chisel3.util._

/** Register offsets of the Bonsai engine (T3). Reset is 0 except `LSB = 40` and `OUT_SHIFT = 16`. */
object BonsaiDma {
  val mutants: Set[String] = Set("bonsai-arb-swap")

  object Regs {
    val Ctrl      = 0x00
    val Status    = 0x04
    val WSigns    = 0x08
    val WScales   = 0x0c
    val Acts      = 0x10
    val Out       = 0x14
    val Rows      = 0x18
    val Cols      = 0x1c
    val Lsb       = 0x20
    val OutShift  = 0x24
    val Qsum0     = 0x28
    val Qsum1     = 0x2c
    val Qsum2     = 0x30
    val Qsum3     = 0x34
    val CycBusy   = 0x38
    val CycStream = 0x3c
    val CycStall  = 0x40
    val Words     = 0x44
  }
}

/** AXI4-Lite DMA, register file and T2 engine for one linear (mode 0) pass.
  *
  * The master has one transaction outstanding, read or write. Reads of RAM are issued back to
  * back: a new AR in the cycle of the previous R. Sign and scale words land in FIFOs, so the
  * engine's latency does not stall the weight stream. Each finished row sits in an output queue;
  * its AW and W go out on a later row-boundary R, in place of the next AR. Addresses outside
  * `[ramBase, ramBase+ramBytes)` are rejected here: the RAM itself decodes only the low bits of
  * its window.
  *
  * @param ramBase
  *   first RAM address (`MemMap.ramBase`)
  * @param ramBytes
  *   RAM size of this build (`SocConfig.ramBytes`)
  * @param mutant
  *   a known bug for negative tests ([[BonsaiDma.mutants]]). The swap itself is wired in [[Soc]].
  */
class BonsaiDma(ramBase: Long, ramBytes: Int, mutant: Option[String] = None) extends Module {
  require(mutant.forall(BonsaiDma.mutants.contains), s"unknown mutant $mutant")
  require(ramBytes > 0 && (ramBytes & (ramBytes - 1)) == 0, s"RAM size $ramBytes is not a power of two")
  val io = IO(new Bundle {
    val axi  = new Axi4LiteIO
    val port = Flipped(new riscv.MemPort)
  })

  import BonsaiDma.Regs._

  val ctrlMode  = RegInit(0.U(2.W))
  val wSigns    = RegInit(0.U(32.W))
  val wScales   = RegInit(0.U(32.W))
  val actsAddr  = RegInit(0.U(32.W))
  val outAddr   = RegInit(0.U(32.W))
  val rowsReg   = RegInit(0.U(32.W))
  val colsReg   = RegInit(0.U(32.W))
  val lsbReg    = RegInit(40.U(32.W))
  val outShiftR = RegInit(16.U(32.W))
  val qsum      = RegInit(VecInit(Seq.fill(4)(0.U(32.W))))
  val busy      = RegInit(false.B)
  val done      = RegInit(false.B)
  val err       = RegInit(false.B)
  val ovfSticky = RegInit(false.B)
  val cycBusy   = RegInit(0.U(32.W))
  val cycStream = RegInit(0.U(32.W))
  val cycStall  = RegInit(0.U(32.W))
  val words     = RegInit(0.U(32.W))

  val engine = Module(new BonsaiEngine)
  engine.io.lsb      := lsbReg(5, 0)
  engine.io.outShift := outShiftR(5, 0)
  engine.io.mode     := false.B

  val ramLo = ramBase.U(33.W)
  val ramHi = (ramBase + ramBytes).U(33.W)
  def inRam(addr: UInt, bytes: UInt): Bool = {
    val start = addr.pad(33)
    val end   = start +& bytes.pad(33)
    addr(1, 0) === 0.U && start >= ramLo && end <= ramHi && end >= start
  }

  def descriptorOk(mode: UInt): Bool = {
    val colsOk = colsReg =/= 0.U && colsReg(6, 0) === 0.U && colsReg <= 512.U
    val modeOk = mode === 0.U || (mode === 1.U && colsReg === 128.U)
    val actBytes   = (colsReg >> 5) * 34.U
    val signBytes  = rowsReg * (colsReg >> 5) << 2
    val scaleWords = (rowsReg * colsReg + 255.U) >> 8
    modeOk && rowsReg =/= 0.U && colsOk &&
    inRam(wSigns, signBytes) && inRam(wScales, scaleWords << 2) &&
    inRam(actsAddr, actBytes) && inRam(outAddr, rowsReg << 2)
  }

  val sIdle :: sActs :: sWeights :: sWrite :: sDrain :: Nil = Enum(5)
  val state = RegInit(sIdle)

  val actWords     = Reg(UInt(10.W))
  val signsPerRow  = Reg(UInt(8.W))
  val scalesPerRow = Reg(UInt(4.W))
  val totalScales  = Reg(UInt(32.W))
  val actIdx       = Reg(UInt(10.W))
  val fetchRow     = Reg(UInt(32.W))
  val signIdx      = Reg(UInt(8.W))
  val scaleGot     = Reg(UInt(32.W))
  val scaleWord    = Reg(UInt(32.W))
  val fetchDone    = RegInit(false.B)

  val actMem = Mem(136, UInt(32.W))
  def actByte(off: UInt): UInt = (actMem.read(off >> 2) >> (off(1, 0) << 3))(7, 0)

  val signMem    = Mem(4096, UInt(32.W))
  val signHead   = RegInit(0.U(12.W))
  val signTail   = RegInit(0.U(12.W))
  val signCount  = RegInit(0.U(13.W))
  val scaleBuf   = Reg(Vec(1024, UInt(16.W)))
  val scaleHead  = RegInit(0.U(10.W))
  val scaleTail  = RegInit(0.U(10.W))
  val scaleCount = RegInit(0.U(11.W))
  val outData    = Reg(Vec(16, UInt(32.W)))
  val outRow     = Reg(Vec(16, UInt(32.W)))
  val outHead    = RegInit(0.U(4.W))
  val outTail    = RegInit(0.U(4.W))
  val outCount   = RegInit(0.U(5.W))

  val feedIdx     = RegInit(0.U(8.W))
  val rowOutCnt   = RegInit(0.U(8.W))
  val compRow     = RegInit(0.U(32.W))
  val rowLive     = RegInit(false.B)
  val engineStart = RegInit(false.B)
  val writesDone  = RegInit(0.U(32.W))

  val streamOn  = RegInit(false.B)
  val sawStream = RegInit(false.B)
  val rdKind    = RegInit(0.U(2.W))
  val rdSignIdx = Reg(UInt(8.W))
  val rdActIdx  = Reg(UInt(10.W))
  val rdScaleTwo = RegInit(false.B)
  val kAct      = 0.U(2.W)
  val kSign     = 1.U(2.W)
  val kScale    = 2.U(2.W)

  val arWait = RegInit(false.B)
  val awWait = RegInit(false.B)
  val wWait  = RegInit(false.B)
  val rdBusy = RegInit(false.B)
  val wrBusy = RegInit(false.B)
  val arHold = Reg(UInt(32.W))
  val awHold = Reg(UInt(32.W))
  val wHold  = Reg(UInt(32.W))
  val live   = !reset.asBool

  val rFire    = io.axi.r.fire
  val bFire    = io.axi.b.fire
  val rErr     = rFire && io.axi.r.bits.resp =/= Axi4Lite.Resp.Okay.U
  val bErr     = bFire && io.axi.b.bits.resp =/= Axi4Lite.Resp.Okay.U
  val respFire = rFire || bFire
  val canIssue = live && busy && !err && (!(rdBusy || wrBusy) || respFire)

  val startRead  = WireDefault(false.B)
  val startWrite = WireDefault(false.B)
  val arAddrNow  = WireDefault(0.U(32.W))
  val awAddrNow  = WireDefault(0.U(32.W))
  val wDataNow   = WireDefault(0.U(32.W))
  val kindNow    = WireDefault(rdKind)
  io.axi.ar.bits.addr := Mux(arWait, arHold, arAddrNow)
  io.axi.aw.bits.addr := Mux(awWait, awHold, awAddrNow)
  io.axi.w.bits.data  := Mux(wWait, wHold, wDataNow)
  io.axi.w.bits.strb  := "b1111".U
  io.axi.ar.valid     := live && (startRead || arWait)
  io.axi.aw.valid     := live && (startWrite || awWait)
  io.axi.w.valid      := live && (startWrite || wWait)
  io.axi.r.ready      := true.B
  io.axi.b.ready      := true.B

  when(!live) {
    arWait := false.B
    awWait := false.B
    wWait  := false.B
  }.otherwise {
    when(io.axi.ar.fire) { arWait := false.B }.elsewhen(startRead) {
      arWait := true.B
      arHold := arAddrNow
    }
    when(io.axi.aw.fire) { awWait := false.B }.elsewhen(startWrite) {
      awWait := true.B
      awHold := awAddrNow
    }
    when(io.axi.w.fire) { wWait := false.B }.elsewhen(startWrite) {
      wWait := true.B
      wHold := wDataNow
    }
  }
  when(rFire) { rdBusy := false.B }
  when(bFire) { wrBusy := false.B }
  when(startRead) {
    rdBusy := true.B
    rdKind := kindNow
  }
  when(startWrite) { wrBusy := true.B }

  def launchRead(addr: UInt, kind: UInt): Unit = {
    arAddrNow := addr
    kindNow   := kind
    startRead := true.B
  }
  def launchWrite(addr: UInt, data: UInt): Unit = {
    awAddrNow  := addr
    wDataNow   := data
    startWrite := true.B
  }

  when(busy) { cycBusy := cycBusy + 1.U }

  val kindFire = Mux(io.axi.ar.fire && startRead, kindNow, rdKind)
  val weightAr = io.axi.ar.fire && (kindFire === kSign || kindFire === kScale)
  val weightR  = rFire && !rErr && (rdKind === kSign || rdKind === kScale)
  val lastWeightR =
    weightR && fetchDone && rdKind === kSign && rdSignIdx + 1.U === signsPerRow
  when(weightAr && !sawStream) {
    sawStream := true.B
    streamOn  := true.B
    cycStream := 1.U
    cycStall  := Mux(weightR, 0.U, 1.U)
  }.elsewhen(streamOn) {
    cycStream := cycStream + 1.U
    when(!weightR) { cycStall := cycStall + 1.U }
    when(lastWeightR) { streamOn := false.B }
  }
  when(weightR) { words := words + 1.U }

  val scalesNeed  = (fetchRow + 1.U) * scalesPerRow
  val needScale   = scaleGot < scalesNeed
  val needSign    = signIdx < signsPerRow
  val scaleRoom   = scaleCount <= 1022.U
  val signRoom    = signCount =/= 4096.U
  val rowBoundR   = rFire && !rErr && rdKind === kSign && rdSignIdx + 1.U === signsPerRow
  val insertWrite = rowBoundR && outCount =/= 0.U && !fetchDone

  when(state === sActs && canIssue && actIdx < actWords) {
    launchRead(actsAddr + (actIdx << 2), kAct)
  }
  when(state === sActs && io.axi.ar.fire) {
    rdActIdx := actIdx
    actIdx   := actIdx + 1.U
  }
  when(state === sActs && rFire && !rErr) {
    actMem.write(rdActIdx, io.axi.r.bits.data)
    when(rdActIdx + 1.U === actWords) { state := sWeights }
  }

  when(state === sWeights && canIssue && !fetchDone) {
    when(insertWrite) {
      launchWrite(outAddr + (outRow(outHead) << 2), outData(outHead))
      state := sWrite
    }.elsewhen(needScale && scaleRoom) {
      launchRead(wScales + (scaleWord << 2), kScale)
    }.elsewhen(needSign && signRoom) {
      launchRead(wSigns + ((fetchRow * signsPerRow + signIdx) << 2), kSign)
    }
  }
  when((state === sWeights || state === sWrite) && io.axi.ar.fire && kindFire === kScale) {
    val takeTwo = scaleGot(0) === 0.U && scaleGot + 1.U < totalScales
    rdScaleTwo := takeTwo
    scaleWord  := scaleWord + 1.U
    scaleGot   := scaleGot + Mux(takeTwo, 2.U, 1.U)
  }
  when((state === sWeights || state === sWrite) && io.axi.ar.fire && kindFire === kSign) {
    rdSignIdx := signIdx
    when(signIdx + 1.U === signsPerRow) {
      signIdx := 0.U
      when(fetchRow + 1.U === rowsReg) {
        fetchDone := true.B
      }.otherwise {
        fetchRow := fetchRow + 1.U
      }
    }.otherwise {
      signIdx := signIdx + 1.U
    }
  }

  val signPush   = state === sWeights && rFire && !rErr && rdKind === kSign
  val scalePush  = state === sWeights && rFire && !rErr && rdKind === kScale
  when(signPush) {
    signMem.write(signTail, io.axi.r.bits.data)
    signTail := signTail + 1.U
  }
  when(scalePush) {
    scaleBuf(scaleTail) := io.axi.r.bits.data(15, 0)
    when(rdScaleTwo) {
      scaleBuf(scaleTail + 1.U) := io.axi.r.bits.data(31, 16)
      scaleTail := scaleTail + 2.U
    }.otherwise {
      scaleTail := scaleTail + 1.U
    }
  }

  val popOut = state === sWrite && bFire && !bErr
  when(popOut) {
    outHead    := outHead + 1.U
    writesDone := writesDone + 1.U
    state      := Mux(fetchDone, sDrain, sWeights)
  }
  when(state === sWrite && bFire && !bErr && !fetchDone && canIssue) {
    when(needScale && scaleRoom) {
      launchRead(wScales + (scaleWord << 2), kScale)
    }.elsewhen(needSign && signRoom) {
      launchRead(wSigns + ((fetchRow * signsPerRow + signIdx) << 2), kSign)
    }
  }

  when(rErr || bErr) { err := true.B }

  val haveSign  = signCount =/= 0.U
  val haveScale = scaleCount =/= 0.U
  engine.io.start  := engineStart
  engine.io.valid  := rowLive && !engineStart && feedIdx < signsPerRow && haveSign && haveScale
  engine.io.bits   := signMem.read(signHead)
  engine.io.scaleW := scaleBuf(scaleHead)
  val actOff = feedIdx * 34.U
  engine.io.scaleA := Cat(actByte(actOff + 1.U), actByte(actOff))
  for (lane <- 0 until 32) {
    engine.io.acts(lane) := actByte(actOff + 2.U + lane.U).asSInt
  }
  when(engineStart) { engineStart := false.B }

  val feeding  = engine.io.valid
  val scalePop = feeding && (feedIdx + 1.U === signsPerRow || (feedIdx + 1.U)(1, 0) === 0.U)
  when(feeding) {
    signHead := signHead + 1.U
    feedIdx  := feedIdx + 1.U
  }
  when(scalePop) { scaleHead := scaleHead + 1.U }
  when(signPush || feeding) {
    signCount := signCount + signPush.asUInt - feeding.asUInt
  }
  when(scalePush || scalePop) {
    scaleCount := scaleCount + Mux(scalePush && rdScaleTwo, 2.U, scalePush.asUInt) - scalePop.asUInt
  }

  when((state === sWeights || state === sWrite || state === sDrain) && !err) {
    when(!rowLive && compRow < rowsReg && haveSign && haveScale) {
      engineStart := true.B
      rowLive     := true.B
      feedIdx     := 0.U
      rowOutCnt   := 0.U
    }
  }
  val rowDone = engine.io.outValid && rowLive && rowOutCnt + 1.U === signsPerRow
  when(engine.io.outValid && rowLive) {
    rowOutCnt := rowOutCnt + 1.U
    when(rowOutCnt + 1.U === signsPerRow) {
      outData(outTail) := engine.io.out.asUInt
      outRow(outTail)  := compRow
      outTail          := outTail + 1.U
      ovfSticky        := ovfSticky || engine.io.ovf
      rowLive          := false.B
      feedIdx          := 0.U
      compRow          := compRow + 1.U
    }
  }
  when(rowDone || popOut) {
    outCount := outCount + rowDone.asUInt - popOut.asUInt
  }

  when(state === sDrain && canIssue) {
    when(outCount =/= 0.U) {
      launchWrite(outAddr + (outRow(outHead) << 2), outData(outHead))
      state := sWrite
    }.elsewhen(writesDone === rowsReg && !rowLive && compRow === rowsReg && !(rdBusy || wrBusy)) {
      busy  := false.B
      done  := true.B
      state := sIdle
    }
  }
  when(state === sWeights && fetchDone && rFire && !rErr) {
    state := sDrain
  }

  when(err && busy && !(rdBusy || wrBusy) && !startRead && !startWrite) {
    busy     := false.B
    state    := sIdle
    streamOn := false.B
  }

  val preq   = io.port.req
  val offset = preq.bits.addr(11, 0)
  val status = Cat(0.U(28.W), err, ovfSticky, done, busy)
  preq.ready              := true.B
  io.port.resp.valid      := preq.valid
  io.port.resp.bits.error := false.B
  io.port.resp.bits.rdata := MuxLookup(offset, 0.U)(
    Seq(
      Ctrl.U      -> Cat(0.U(29.W), ctrlMode, 0.U(1.W)),
      Status.U    -> status,
      WSigns.U    -> wSigns,
      WScales.U   -> wScales,
      Acts.U      -> actsAddr,
      Out.U       -> outAddr,
      Rows.U      -> rowsReg,
      Cols.U      -> colsReg,
      Lsb.U       -> lsbReg,
      OutShift.U  -> outShiftR,
      Qsum0.U     -> qsum(0),
      Qsum1.U     -> qsum(1),
      Qsum2.U     -> qsum(2),
      Qsum3.U     -> qsum(3),
      CycBusy.U   -> cycBusy,
      CycStream.U -> cycStream,
      CycStall.U  -> cycStall,
      Words.U     -> words
    )
  )

  val whole   = preq.fire && preq.bits.wstrb === "b1111".U
  val startWr = whole && offset === Ctrl.U && preq.bits.wdata(0)
  when(whole && !startWr && !busy) {
    switch(offset) {
      is(Ctrl.U) { ctrlMode := preq.bits.wdata(2, 1) }
      is(WSigns.U) { wSigns := preq.bits.wdata }
      is(WScales.U) { wScales := preq.bits.wdata }
      is(Acts.U) { actsAddr := preq.bits.wdata }
      is(Out.U) { outAddr := preq.bits.wdata }
      is(Rows.U) { rowsReg := preq.bits.wdata }
      is(Cols.U) { colsReg := preq.bits.wdata }
      is(Lsb.U) { lsbReg := preq.bits.wdata }
      is(OutShift.U) { outShiftR := preq.bits.wdata }
      is(Qsum0.U) { qsum(0) := preq.bits.wdata }
      is(Qsum1.U) { qsum(1) := preq.bits.wdata }
      is(Qsum2.U) { qsum(2) := preq.bits.wdata }
      is(Qsum3.U) { qsum(3) := preq.bits.wdata }
    }
  }
  when(startWr && !busy) {
    val mode = preq.bits.wdata(2, 1)
    ctrlMode  := mode
    done      := false.B
    err       := false.B
    ovfSticky := false.B
    cycBusy   := 1.U
    cycStream := 0.U
    cycStall  := 0.U
    words     := 0.U
    when(descriptorOk(mode) && mode === 0.U) {
      busy         := true.B
      state        := sActs
      actWords     := ((colsReg >> 5) * 34.U) >> 2
      signsPerRow  := (colsReg >> 5)(7, 0)
      scalesPerRow := (colsReg >> 7)(3, 0)
      totalScales  := rowsReg * (colsReg >> 7)
      actIdx       := 0.U
      fetchRow     := 0.U
      signIdx      := 0.U
      scaleGot     := 0.U
      scaleWord    := 0.U
      fetchDone    := false.B
      signHead     := 0.U
      signTail     := 0.U
      signCount    := 0.U
      scaleHead    := 0.U
      scaleTail    := 0.U
      scaleCount   := 0.U
      outHead      := 0.U
      outTail      := 0.U
      outCount     := 0.U
      feedIdx      := 0.U
      rowOutCnt    := 0.U
      compRow      := 0.U
      rowLive      := false.B
      engineStart  := false.B
      writesDone   := 0.U
      streamOn     := false.B
      sawStream    := false.B
    }.otherwise {
      err := true.B
    }
  }
}
