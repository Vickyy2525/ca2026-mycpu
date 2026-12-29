// SPDX-License-Identifier: MIT
// MyCPU is freely redistributable under the MIT License. See the file
// "LICENSE" for information on usage and redistribution of this file.

package mycpu.soc

import java.nio.file.{Files, Paths}

import chisel3._
import chisel3.util._
import chisel3.simulator.scalatest.ChiselSim
import mycpu.common.MemMap
import org.scalatest.flatspec.AnyFlatSpec

/** T3: the DMA, the RAM arbiter and the engine registers. The mode-1 `scores` pass of `stream`
  * waits for T4.
  */
class BonsaiDmaSpec extends AnyFlatSpec with ChiselSim {
  import Axi4Lite.Resp._
  import BonsaiDma.Regs._

  private val ramBase  = MemMap.ramBase
  private val ramBytes = 1 << 16
  private val timeout  = 200000

  class Fixture(swap: Boolean = false, bytes: Int = ramBytes) extends Module {
    val io = IO(new Bundle {
      val high       = Flipped(new Axi4LiteIO)
      val port       = Flipped(new riscv.MemPort)
      val load       = Input(Valid(new riscv.LoadPort))
      val dmaArValid = Output(Bool())
      val dmaArReady = Output(Bool())
      val dmaArFire  = Output(Bool())
      val dmaArAddr  = Output(UInt(32.W))
      val dmaRFire   = Output(Bool())
      val dmaAwValid = Output(Bool())
      val dmaAwReady = Output(Bool())
      val dmaAwFire  = Output(Bool())
      val dmaWValid  = Output(Bool())
      val dmaWReady  = Output(Bool())
      val dmaBValid  = Output(Bool())
      val dmaBFire   = Output(Bool())
    })
    val ram = Module(new Axi4LiteRam(bytes / 4, syncRead = true, WaitStates.Fixed(0)))
    val dma = Module(new BonsaiDma(ramBase, bytes))
    val arb = Module(new Axi4LiteArbiter)
    ram.io.i.ar.valid     := false.B
    ram.io.i.aw.valid     := false.B
    ram.io.i.w.valid      := false.B
    ram.io.i.r.ready      := true.B
    ram.io.i.b.ready      := true.B
    ram.io.i.ar.bits.addr := 0.U
    ram.io.i.aw.bits.addr := 0.U
    ram.io.i.w.bits.data  := 0.U
    ram.io.i.w.bits.strb  := 0.U
    ram.io.load           := io.load
    dma.io.port <> io.port
    if (swap) {
      arb.io.high <> dma.io.axi
      arb.io.low <> io.high
    } else {
      arb.io.high <> io.high
      arb.io.low <> dma.io.axi
    }
    ram.io.d <> arb.io.slave
    io.dmaArValid := dma.io.axi.ar.valid
    io.dmaArReady := dma.io.axi.ar.ready
    io.dmaArFire  := dma.io.axi.ar.fire
    io.dmaArAddr  := dma.io.axi.ar.bits.addr
    io.dmaRFire   := dma.io.axi.r.fire
    io.dmaAwValid := dma.io.axi.aw.valid
    io.dmaAwReady := dma.io.axi.aw.ready
    io.dmaAwFire  := dma.io.axi.aw.fire
    io.dmaWValid  := dma.io.axi.w.valid
    io.dmaWReady  := dma.io.axi.w.ready
    io.dmaBValid  := dma.io.axi.b.valid
    io.dmaBFire   := dma.io.axi.b.fire
    Axi4LiteChecker(dma.io.axi)
    Axi4LiteChecker(io.high)
    Axi4LiteChecker(arb.io.slave, 2)
  }

  private def idleHigh(c: Fixture): Unit = {
    c.io.high.ar.valid.poke(false.B)
    c.io.high.aw.valid.poke(false.B)
    c.io.high.w.valid.poke(false.B)
    c.io.high.r.ready.poke(true.B)
    c.io.high.b.ready.poke(true.B)
  }

  private def idlePort(c: Fixture): Unit = {
    c.io.port.req.valid.poke(false.B)
    c.io.load.valid.poke(false.B)
  }

  private def portWrite(c: Fixture, offset: Int, data: Long): Unit = {
    c.io.port.req.valid.poke(true.B)
    c.io.port.req.bits.addr.poke((MemMap.bonsaiBase + offset).U)
    c.io.port.req.bits.wdata.poke(data.U)
    c.io.port.req.bits.wstrb.poke(0xf.U)
    c.clock.step()
    idlePort(c)
  }

  private def portRead(c: Fixture, offset: Int): Long = {
    c.io.port.req.valid.poke(true.B)
    c.io.port.req.bits.addr.poke((MemMap.bonsaiBase + offset).U)
    c.io.port.req.bits.wdata.poke(0.U)
    c.io.port.req.bits.wstrb.poke(0.U)
    val v = c.io.port.resp.bits.rdata.peek().litValue.toLong
    idlePort(c)
    v
  }

  private def peekStatus(c: Fixture): Long = portRead(c, Status)

  private def loadRam(c: Fixture, words: Seq[(Long, Long)]): Unit = {
    idleHigh(c)
    idlePort(c)
    for ((addr, data) <- words) {
      c.io.load.valid.poke(true.B)
      c.io.load.bits.addr.poke(addr.U)
      c.io.load.bits.data.poke(data.U)
      c.clock.step()
    }
    c.io.load.valid.poke(false.B)
  }

  private def bytesToWords(base: Long, bytes: Array[Byte]): Seq[(Long, Long)] = {
    val padded = bytes ++ Array.fill((4 - bytes.length % 4) % 4)(0.toByte)
    padded.grouped(4).zipWithIndex.map { case (w, i) =>
      val word = (w(0) & 0xffL) | ((w(1) & 0xffL) << 8) | ((w(2) & 0xffL) << 16) | ((w(3) & 0xffL) << 24)
      (base + 4L * i, word)
    }.toSeq
  }

  private def program(
      c: Fixture,
      signs: Long,
      scales: Long,
      acts: Long,
      out: Long,
      rows: Int,
      cols: Int,
      mode: Int = 0
  ): Unit = {
    portWrite(c, WSigns, signs)
    portWrite(c, WScales, scales)
    portWrite(c, Acts, acts)
    portWrite(c, Out, out)
    portWrite(c, Rows, rows)
    portWrite(c, Cols, cols)
    portWrite(c, Lsb, 40)
    portWrite(c, OutShift, 16)
    portWrite(c, Ctrl, (mode << 1) | 1)
  }

  private def waitDone(c: Fixture, limit: Int = timeout): Long = {
    var n      = 0
    var status = peekStatus(c)
    while ((status & 1) != 0 && n < limit) {
      idleHigh(c)
      idlePort(c)
      c.clock.step()
      n += 1
      status = peekStatus(c)
    }
    assert(n < limit, s"DMA still busy after $limit cycles, STATUS=$status")
    status
  }

  private val root = sys.props.get("mycpu.root").map(Paths.get(_)).getOrElse(Paths.get(".").toAbsolutePath)
  private def readBin(name: String): Array[Byte] =
    Files.readAllBytes(root.resolve("results/t1").resolve(name))

  private def u32le(b: Array[Byte], i: Int): Long =
    (b(i) & 0xffL) | ((b(i + 1) & 0xffL) << 8) | ((b(i + 2) & 0xffL) << 16) | ((b(i + 3) & 0xffL) << 24)

  "BonsaiDma" should "serve the CPU first when both raise ARVALID together" in {
    def cpuFirst(swap: Boolean): Boolean = {
      var cpuWon = false
      simulate(new Fixture(swap)) { c =>
        idleHigh(c)
        idlePort(c)
        loadRam(c, Seq((ramBase, 0x11111111L), (ramBase + 4, 0x22222222L)))
        program(c, ramBase, ramBase + 0x100, ramBase + 0x200, ramBase + 0x300, 1, 128)
        var saw = false
        var n   = 0
        while (!saw && n < 200) {
          idleHigh(c)
          idlePort(c)
          c.clock.step()
          n += 1
          if (c.io.dmaArValid.peek().litToBoolean) {
            c.io.high.ar.valid.poke(true.B)
            c.io.high.ar.bits.addr.poke((ramBase + 4).U)
            saw = true
          }
        }
        assert(saw, "DMA never raised ARVALID")
        val highReady = c.io.high.ar.ready.peek().litToBoolean
        val dmaReady  = c.io.dmaArReady.peek().litToBoolean
        cpuWon = highReady && !dmaReady
        c.io.high.ar.valid.poke(false.B)
        waitDone(c)
      }
      cpuWon
    }
    assert(cpuFirst(swap = false), "CPU read was not served first")
    assert(!cpuFirst(swap = true), "mutant still served the CPU first")
    println("mutant bonsai-arb-swap killed")
    info("mutant bonsai-arb-swap killed")
  }

  it should "hold the write channel for the DMA until its B when the CPU store arrives" in {
    simulate(new Fixture()) { c =>
      idleHigh(c)
      idlePort(c)
      val signs = ramBase
      loadRam(
        c,
        bytesToWords(signs, readBin("signs.bin").take(64)) ++
          bytesToWords(ramBase + 0x200, readBin("scales.bin").take(8)) ++
          bytesToWords(ramBase + 0x400, readBin("acts.bin").take(136))
      )
      program(c, signs, ramBase + 0x200, ramBase + 0x400, ramBase + 0x800, 2, 128)
      var dmaWrite = false
      var n        = 0
      while (!dmaWrite && n < timeout) {
        idleHigh(c)
        idlePort(c)
        dmaWrite = c.io.dmaAwValid.peek().litToBoolean
        if (!dmaWrite) {
          c.clock.step()
          n += 1
        }
      }
      assert(dmaWrite, "DMA never started a write")
      var cpuB = false
      var dmaB = false
      var posted = false
      n = 0
      while (!cpuB && n < 50) {
        if (c.io.dmaBValid.peek().litToBoolean || c.io.dmaBFire.peek().litToBoolean) dmaB = true
        if (!posted && (c.io.dmaAwFire.peek().litToBoolean || dmaB ||
            (c.io.dmaAwValid.peek().litToBoolean && !c.io.dmaAwReady.peek().litToBoolean))) {
          c.clock.step()
          if (c.io.dmaBValid.peek().litToBoolean || c.io.dmaBFire.peek().litToBoolean) dmaB = true
          c.io.high.aw.valid.poke(true.B)
          c.io.high.w.valid.poke(true.B)
          c.io.high.aw.bits.addr.poke((ramBase + 0x900).U)
          c.io.high.w.bits.data.poke(0xa5a5a5a5L.U)
          c.io.high.w.bits.strb.poke(0xf.U)
          posted = true
        }
        if (c.io.high.b.valid.peek().litToBoolean) {
          cpuB = true
          assert(dmaB, "CPU B arrived before the DMA B")
        }
        if (!cpuB) {
          c.clock.step()
          n += 1
        }
      }
      assert(cpuB, "CPU store did not complete")
      idleHigh(c)
      waitDone(c)
    }
  }

  it should "complete a CPU read and a DMA write in the same cycle" in {
    simulate(new Fixture()) { c =>
      idleHigh(c)
      idlePort(c)
      loadRam(
        c,
        bytesToWords(ramBase, readBin("signs.bin").take(64)) ++
          bytesToWords(ramBase + 0x200, readBin("scales.bin").take(8)) ++
          bytesToWords(ramBase + 0x400, readBin("acts.bin").take(136))
      )
      program(c, ramBase, ramBase + 0x200, ramBase + 0x400, ramBase + 0x800, 2, 128)
      var mixed = false
      var n     = 0
      while (!mixed && n < timeout) {
        idleHigh(c)
        idlePort(c)
        if (c.io.dmaAwValid.peek().litToBoolean) {
          c.io.high.ar.valid.poke(true.B)
          c.io.high.ar.bits.addr.poke(ramBase.U)
        }
        mixed = c.io.dmaAwFire.peek().litToBoolean &&
          c.io.high.ar.valid.peek().litToBoolean &&
          c.io.high.ar.ready.peek().litToBoolean
        if (!mixed) {
          c.clock.step()
          n += 1
        }
      }
      assert(mixed, "CPU read and DMA write did not proceed together")
      idleHigh(c)
      waitDone(c)
    }
  }

  private def inWeights(addr: Long, signsA: Long, signsB: Long, scalesA: Long, scalesB: Long): Boolean =
    (addr >= signsA && addr < signsB) || (addr >= scalesA && addr < scalesB)

  it should "stream the T1 tile and match an independent monitor" in {
    simulate(new Fixture(bytes = 1 << 16)) { c =>
      idleHigh(c)
      idlePort(c)
      val signsA  = ramBase
      val scalesA = ramBase + 0x4000
      val actsA   = ramBase + 0x5000
      val outA    = ramBase + 0x6000
      val signs   = readBin("signs.bin")
      val scales  = readBin("scales.bin")
      val acts    = readBin("acts.bin")
      loadRam(c, bytesToWords(signsA, signs) ++ bytesToWords(scalesA, scales) ++ bytesToWords(actsA, acts))
      program(c, signsA, scalesA, actsA, outA, 256, 512)
      var words     = 0
      var firstAr   = Option.empty[Long]
      var lastR     = Option.empty[Long]
      var cycle     = 0L
      var status    = 1L
      var weightOut = false
      val signsB    = signsA + signs.length
      val scalesB   = scalesA + scales.length
      while ((status & 1) != 0 && cycle < timeout) {
        idleHigh(c)
        idlePort(c)
        val ar   = c.io.dmaArFire.peek().litToBoolean
        val r    = c.io.dmaRFire.peek().litToBoolean
        val addr = c.io.dmaArAddr.peek().litValue.toLong
        if (r && weightOut) {
          words += 1
          lastR = Some(cycle)
          weightOut = false
        }
        if (ar) {
          weightOut = inWeights(addr, signsA, signsB, scalesA, scalesB)
          if (weightOut && firstAr.isEmpty) firstAr = Some(cycle)
        }
        status = peekStatus(c)
        c.clock.step()
        cycle += 1
      }
      status = waitDone(c)
      assert((status & 8) == 0, s"stream set ERR, STATUS=$status")
      val dmaWords  = portRead(c, Words)
      val dmaStream = portRead(c, CycStream)
      val dmaBusy   = portRead(c, CycBusy)
      val monStream = lastR.get - firstAr.get + 1
      println(s"dma: words=$dmaWords cyc_stream=$dmaStream cyc_busy=$dmaBusy")
      println(s"monitor: words=$words cyc_stream=$monStream")
      info(s"dma: words=$dmaWords cyc_stream=$dmaStream cyc_busy=$dmaBusy")
      info(s"monitor: words=$words cyc_stream=$monStream")
      assert(dmaWords == 4608, s"WORDS $dmaWords")
      assert(words == dmaWords, s"monitor words $words != DMA $dmaWords")
      assert(monStream == dmaStream, s"monitor cyc_stream $monStream != DMA $dmaStream")
    }
  }

  it should "run the same tile transfer as a fallback floor" in {
    simulate(new Fixture()) { c =>
      idleHigh(c)
      idlePort(c)
      val signsA  = ramBase
      val scalesA = ramBase + 0x4000
      val actsA   = ramBase + 0x5000
      val outA    = ramBase + 0x6000
      loadRam(
        c,
        bytesToWords(signsA, readBin("signs.bin")) ++ bytesToWords(scalesA, readBin("scales.bin")) ++
          bytesToWords(actsA, readBin("acts.bin"))
      )
      program(c, signsA, scalesA, actsA, outA, 256, 512)
      waitDone(c)
      val w = portRead(c, Words)
      val s = portRead(c, CycStream)
      val b = portRead(c, CycBusy)
      println(s"fallback: words=$w cyc_stream=$s cyc_busy=$b")
      info(s"fallback: words=$w cyc_stream=$s cyc_busy=$b")
      assert(w == 4608)
    }
  }

  it should "reject every ERR descriptor with no bus request and accept the RAM-end buffer" in {
    simulate(new Fixture()) { c =>
      idleHigh(c)
      idlePort(c)
      var rejected = 0
      var requests = 0
      def trial(body: => Unit): Unit = {
        idleHigh(c)
        idlePort(c)
        body
        var n   = 0
        var saw = false
        while (n < 8) {
          if (c.io.dmaArValid.peek().litToBoolean || c.io.dmaAwValid.peek().litToBoolean) saw = true
          c.clock.step()
          n += 1
        }
        val st = peekStatus(c)
        assert((st & 8) != 0, s"ERR not set, STATUS=$st")
        if (saw) requests += 1
        rejected += 1
      }
      val ok = ramBase
      trial { program(c, ok + 1, ok, ok, ok, 1, 128) }
      trial { program(c, ok, ok + 2, ok, ok, 1, 128) }
      trial { program(c, ramBase + ramBytes - 4, ok, ok, ok, 2, 512) }
      trial { program(c, 0xfffffff0L, ok, ok, ok, 1, 128) }
      trial { program(c, ok, ok, ok, ok, 0, 128) }
      trial { program(c, ok, ok, ok, ok, 1, 0) }
      trial { program(c, ok, ok, ok, ok, 1, 64) }
      trial { program(c, ok, ok, ok, ok, 1, 640) }
      trial { program(c, ok, ok, ok, ok, 1, 128, mode = 2) }
      trial { program(c, ok, ok, ok, ok, 1, 128, mode = 3) }
      trial { program(c, ok, ok, ok, ok, 1, 256, mode = 1) }

      val actsEnd = ramBase + ramBytes
      val actsA   = actsEnd - 136
      val outA    = actsA - 4
      val scalesA = outA - 4
      val signsA  = scalesA - 16
      loadRam(
        c,
        bytesToWords(signsA, readBin("signs.bin").take(16)) ++
          bytesToWords(scalesA, readBin("scales.bin").take(4)) ++
          bytesToWords(actsA, readBin("acts.bin").take(136))
      )
      program(c, signsA, scalesA, actsA, outA, 1, 128)
      val st = waitDone(c)
      assert((st & 8) == 0, s"boundary buffer rejected, STATUS=$st")
      assert((st & 2) != 0, s"boundary buffer did not finish, STATUS=$st")
      rejected += 0
      println(s"errors: $rejected rejected, $requests bus requests")
      info(s"errors: $rejected rejected, $requests bus requests")
      assert(requests == 0)
    }

    simulate(new FaultFixture) { c =>
      idleFault(c)
      loadFault(c)
      c.io.fault.poke(1.U)
      programF(c)
      val st = waitFault(c)
      assert((st & 8) != 0, s"injected SLVERR did not set ERR, STATUS=$st")
      assert((st & 1) == 0, "busy stayed set after the injected SLVERR")
    }
  }

  it should "restart after a mid-pass read or write SLVERR" in {
    var mismatches = 0
    var runs       = 0
    val signs      = readBin("signs.bin")
    val scales     = readBin("scales.bin")
    val acts       = readBin("acts.bin")
    simulate(new FaultFixture) { c =>
      idleFault(c)
      loadFault(c)
      for (kind <- Seq("read", "write"); awFirst <- Seq(true, false); delay <- 0 to 3) {
        c.io.fault.poke(kind match { case "read" => 1.U; case _ => 2.U })
        c.io.delay.poke(delay.U)
        c.io.awFirst.poke(awFirst.B)
        programF(c)
        val st = waitFault(c)
        assert((st & 8) != 0, s"$kind SLVERR did not set ERR")
        assert((st & 1) == 0, "busy stayed set after the fault drained")
        c.io.fault.poke(0.U)
        programF(c)
        val st2 = waitFault(c)
        assert((st2 & 2) != 0 && (st2 & 8) == 0, s"restart failed STATUS=$st2")
        val model = goldenOut(signs, scales, acts, 2, 128)
        for (r <- 0 until 2) {
          val got = peekMem(c, ramBase + 0x800 + 4L * r)
          val exp = model(r) & 0xffffffffL
          if (got != exp) {
            mismatches += 1
            println(f"fault-restart $kind awFirst=$awFirst delay=$delay row $r got 0x$got%x expected 0x$exp%x")
          }
        }
        runs += 1
      }
    }
    println(s"fault-restart: $runs runs, $mismatches mismatches")
    info(s"fault-restart: $runs runs, $mismatches mismatches")
    assert(mismatches == 0)
  }

  it should "match the Scala model on 12 row/column shapes" in {
    var mismatches = 0
    simulate(new Fixture()) { c =>
      idleHigh(c)
      idlePort(c)
      val signs  = readBin("signs.bin")
      val scales = readBin("scales.bin")
      val acts   = readBin("acts.bin")
      for (rows <- 1 to 3; cols <- Seq(128, 256, 384, 512)) {
        val signsA     = ramBase
        val scalesA    = ramBase + 0x4000
        val actsA      = ramBase + 0x5000
        val outA       = ramBase + 0x6000
        val signBytes  = rows * (cols / 32) * 4
        val scaleBytes = ((rows * cols + 255) / 256) * 4
        val actBytes   = (cols / 32) * 34
        loadRam(
          c,
          bytesToWords(signsA, signs.take(signBytes)) ++
            bytesToWords(scalesA, scales.take(scaleBytes)) ++
            bytesToWords(actsA, acts.take(actBytes))
        )
        program(c, signsA, scalesA, actsA, outA, rows, cols)
        val st = waitDone(c)
        assert((st & 8) == 0, s"shape $rows x $cols ERR STATUS=$st")
        val model = goldenOut(signs, scales, acts, rows, cols)
        val cpu   = new RawMaster(c.io.high, () => c.clock.step())
        cpu.idle()
        for (r <- 0 until rows) {
          val got = cpu.read(outA + 4L * r).data
          val exp = model(r) & 0xffffffffL
          if (got != exp) {
            mismatches += 1
            println(f"shape $rows x $cols row $r got 0x$got%x expected 0x$exp%x")
          }
        }
      }
    }
    println(s"shapes: 12 runs, $mismatches mismatches")
    info(s"shapes: 12 runs, $mismatches mismatches")
    assert(mismatches == 0)
  }

  class FaultFixture extends Module {
    val io = IO(new Bundle {
      val port     = Flipped(new riscv.MemPort)
      val load     = Input(Valid(new riscv.LoadPort))
      val fault    = Input(UInt(2.W))
      val delay    = Input(UInt(2.W))
      val awFirst  = Input(Bool())
      val peekAddr = Input(UInt(32.W))
      val peekData = Output(UInt(32.W))
    })
    val dma = Module(new BonsaiDma(ramBase, ramBytes))
    dma.io.port <> io.port
    val mem = Mem(ramBytes / 4, UInt(32.W))
    when(io.load.valid) { mem.write(io.load.bits.addr(log2Ceil(ramBytes) + 1, 2), io.load.bits.data) }
    io.peekData := mem.read(io.peekAddr(log2Ceil(ramBytes) + 1, 2))

    val rValid = RegInit(false.B)
    val bValid = RegInit(false.B)
    val rData  = Reg(UInt(32.W))
    val rResp  = Reg(UInt(2.W))
    val bResp  = Reg(UInt(2.W))
    val rWait  = RegInit(0.U(3.W))
    val bWait  = RegInit(0.U(3.W))
    val awGot  = RegInit(false.B)
    val wGot   = RegInit(false.B)
    val reads  = RegInit(0.U(16.W))
    val writes = RegInit(0.U(16.W))
    dma.io.axi.ar.ready := !rValid && rWait === 0.U
    dma.io.axi.aw.ready := !awGot && !bValid && (io.awFirst || !wGot || dma.io.axi.w.valid)
    dma.io.axi.w.ready  := !wGot && !bValid && (!io.awFirst || awGot || dma.io.axi.aw.valid)
    dma.io.axi.r.valid  := rValid
    dma.io.axi.r.bits.data := rData
    dma.io.axi.r.bits.resp := rResp
    dma.io.axi.b.valid     := bValid
    dma.io.axi.b.bits.resp := bResp
    when(dma.io.axi.r.fire) { rValid := false.B }
    when(dma.io.axi.b.fire) { bValid := false.B; awGot := false.B; wGot := false.B }
    val active = dma.io.axi.ar.fire || dma.io.axi.r.fire || dma.io.axi.aw.fire ||
      dma.io.axi.w.fire || dma.io.axi.b.fire || rValid || bValid || rWait =/= 0.U || bWait =/= 0.U
    val gap = RegInit(0.U(4.W))
    when(active) { gap := 0.U }.elsewhen(gap =/= 15.U) { gap := gap + 1.U }
    val newPass = gap >= 8.U
    when(dma.io.axi.ar.fire) {
      val n = Mux(newPass, 0.U, reads)
      rWait := io.delay +& 1.U
      rData := mem.read(dma.io.axi.ar.bits.addr(log2Ceil(ramBytes) + 1, 2))
      reads := n + 1.U
      when(newPass) { writes := 0.U }
      rResp := Mux(io.fault === 1.U && n === 20.U, SlvErr.U, Okay.U)
    }
    when(rWait =/= 0.U) {
      rWait := rWait - 1.U
      when(rWait === 1.U) { rValid := true.B }
    }
    when(dma.io.axi.aw.fire) { awGot := true.B }
    when(dma.io.axi.w.fire) { wGot := true.B }
    val writeNow = (awGot || dma.io.axi.aw.fire) && (wGot || dma.io.axi.w.fire) && !bValid && bWait === 0.U
    when(writeNow) {
      writes := writes + 1.U
      bWait  := io.delay +& 1.U
      bResp  := Mux(io.fault === 2.U && writes === 0.U, SlvErr.U, Okay.U)
      when(io.fault =/= 2.U || writes =/= 0.U) {
        mem.write(dma.io.axi.aw.bits.addr(log2Ceil(ramBytes) + 1, 2), dma.io.axi.w.bits.data)
      }
    }
    when(bWait =/= 0.U) {
      bWait := bWait - 1.U
      when(bWait === 1.U) { bValid := true.B }
    }
    Axi4LiteChecker(dma.io.axi)
  }

  private def idleFault(c: FaultFixture): Unit = {
    c.io.port.req.valid.poke(false.B)
    c.io.load.valid.poke(false.B)
    c.io.fault.poke(0.U)
    c.io.delay.poke(0.U)
    c.io.awFirst.poke(true.B)
    c.io.peekAddr.poke(0.U)
  }

  private def peekMem(c: FaultFixture, addr: Long): Long = {
    c.io.peekAddr.poke(addr.U)
    c.io.peekData.peek().litValue.toLong
  }

  private def loadFault(c: FaultFixture): Unit = {
    val words = bytesToWords(ramBase, readBin("signs.bin").take(128)) ++
      bytesToWords(ramBase + 0x200, readBin("scales.bin").take(16)) ++
      bytesToWords(ramBase + 0x400, readBin("acts.bin").take(136))
    for ((addr, data) <- words) {
      c.io.load.valid.poke(true.B)
      c.io.load.bits.addr.poke(addr.U)
      c.io.load.bits.data.poke(data.U)
      c.clock.step()
    }
    c.io.load.valid.poke(false.B)
  }

  private def programF(c: FaultFixture): Unit = {
    def wr(off: Int, data: Long): Unit = {
      c.io.port.req.valid.poke(true.B)
      c.io.port.req.bits.addr.poke((MemMap.bonsaiBase + off).U)
      c.io.port.req.bits.wdata.poke(data.U)
      c.io.port.req.bits.wstrb.poke(0xf.U)
      c.clock.step()
      c.io.port.req.valid.poke(false.B)
    }
    wr(WSigns, ramBase)
    wr(WScales, ramBase + 0x200)
    wr(Acts, ramBase + 0x400)
    wr(Out, ramBase + 0x800)
    wr(Rows, 2)
    wr(Cols, 128)
    wr(Lsb, 40)
    wr(OutShift, 16)
    wr(Ctrl, 1)
  }

  private def waitFault(c: FaultFixture): Long = {
    var n = 0
    def rd(): Long = {
      c.io.port.req.valid.poke(true.B)
      c.io.port.req.bits.addr.poke((MemMap.bonsaiBase + Status).U)
      c.io.port.req.bits.wstrb.poke(0.U)
      val v = c.io.port.resp.bits.rdata.peek().litValue.toLong
      c.io.port.req.valid.poke(false.B)
      v
    }
    var st = rd()
    while ((st & 1) != 0 && n < timeout) {
      c.clock.step(); n += 1; st = rd()
    }
    st
  }

  private def goldenOut(signs: Array[Byte], scales: Array[Byte], acts: Array[Byte], rows: Int, cols: Int): Array[Long] = {
    val model = new BonsaiEngineModel(40, 16)
    val out   = Array.ofDim[Long](rows)
    val q8    = cols / 32
    for (r <- 0 until rows) {
      model.reset()
      var last = Expect(0, 0, 0, ovf = false)
      for (qb <- 0 until q8) {
        val sign = u32le(signs, (r * q8 + qb) * 4).toInt
        val a    = Array.tabulate(32)(i => acts(qb * 34 + 2 + i).toInt)
        val scaleIndex = r * (cols / 128) + qb / 4
        val sw =
          (scales(scaleIndex * 2) & 0xff) | ((scales(scaleIndex * 2 + 1) & 0xff) << 8)
        val sa = (acts(qb * 34) & 0xff) | ((acts(qb * 34 + 1) & 0xff) << 8)
        last = model.step(Block(mask = false, a, sign, sw, sa))
      }
      out(r) = last.out.toLong
    }
    out
  }
}
