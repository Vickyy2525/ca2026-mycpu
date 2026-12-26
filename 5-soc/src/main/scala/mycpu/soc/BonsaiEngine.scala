// SPDX-License-Identifier: MIT
// MyCPU is freely redistributable under the MIT License. See the file
// "LICENSE" for information on usage and redistribution of this file.

package mycpu.soc

import chisel3._
import chisel3.util._

/** 32-lane signed adder tree for one Q8_0 block.
  *
  * Negate mode (linear kernel) yields `sumi_block`: each lane whose sign bit is 0 is negated, so
  * bit 1 keeps the activation. All-minus with `-128` is `+4096`. Mask mode (score kernel) adds a
  * lane only when its mask bit is set. The tree is pipelined: lane values, then five add stages.
  *
  * @param mutant
  *   a known bug for negative tests ([[BonsaiEngine.mutants]]): `"bonsai-lane31"` drops the
  *   control bit of lane 31, so that lane is always treated as bit 0
  */
class SignTree(mutant: Option[String] = None) extends Module {
  require(mutant.forall(BonsaiEngine.mutants.contains), s"unknown mutant $mutant")
  val io = IO(new Bundle {
    val valid    = Input(Bool())
    val mode     = Input(Bool())
    val acts     = Input(Vec(SignTree.lanes, SInt(8.W)))
    val bits     = Input(UInt(SignTree.lanes.W))
    val outValid = Output(Bool())
    val sum      = Output(SInt(17.W))
  })

  val dropLane31 = mutant.contains("bonsai-lane31")
  val lanes = Wire(Vec(SignTree.lanes, SInt(9.W)))
  for (i <- 0 until SignTree.lanes) {
    val bit = if (dropLane31 && i == 31) false.B else io.bits(i)
    val a   = io.acts(i).pad(9)
    lanes(i) := Mux(io.mode, Mux(bit, a, 0.S(9.W)), Mux(bit, a, -a))
  }

  val s0  = RegEnable(lanes, io.valid)
  val v0  = RegNext(io.valid, false.B)
  val s1  = RegEnable(SignTree.pair(s0), v0)
  val v1  = RegNext(v0, false.B)
  val s2  = RegEnable(SignTree.pair(s1), v1)
  val v2  = RegNext(v1, false.B)
  val s3  = RegEnable(SignTree.pair(s2), v2)
  val v3  = RegNext(v2, false.B)
  val s4  = RegEnable(SignTree.pair(s3), v3)
  val v4  = RegNext(v3, false.B)
  val sum = RegEnable(s4(0) +& s4(1), v4)
  io.outValid := RegNext(v4, false.B)
  io.sum      := sum.pad(17)
}

object SignTree {
  val lanes   = 32
  val latency = 6

  /** Pairwise sum of a power-of-two vector of signed lane or partial sums. */
  def pair(xs: Vec[SInt]): Vec[SInt] = {
    val n   = xs.size / 2
    val out = Wire(Vec(n, SInt((xs(0).getWidth + 1).W)))
    for (i <- 0 until n) out(i) := xs(2 * i) +& xs(2 * i + 1)
    out
  }
}

/** FP16 scale product, block-sum multiply, and saturating 64-bit accumulator.
  *
  * The two scales are multiplied as 11-bit integer mantissas, with subnormals and signs. The
  * product times the block sum is aligned to `2^-LSB` by an arithmetic right shift (floor) when
  * bits fall below the LSB. The accumulator saturates at every addition; `OUT` saturates once
  * after `>>> OUT_SHIFT`. `OVF` is sticky until `start`.
  */
class ScaleUnit extends Module {
  val io = IO(new Bundle {
    val start    = Input(Bool())
    val valid    = Input(Bool())
    val sum      = Input(SInt(17.W))
    val scaleW   = Input(UInt(16.W))
    val scaleA   = Input(UInt(16.W))
    val lsb      = Input(UInt(6.W))
    val outShift = Input(UInt(6.W))
    val acc      = Output(SInt(64.W))
    val ovf      = Output(Bool())
    val out      = Output(SInt(32.W))
  })

  val (signW, mantW, expW) = ScaleUnit.decode(io.scaleW)
  val (signA, mantA, expA) = ScaleUnit.decode(io.scaleA)
  val mantP                = mantW * mantA
  val signP                = signW ^ signA
  val expP                 = expW + expA
  val mag                  = mantP * io.sum.abs.pad(18).asUInt
  val signedProd           = Mux(io.sum < 0.S ^ signP, -(mag.pad(64).asSInt), mag.pad(64).asSInt)
  val shift                = expP + io.lsb.zext
  val wide                 = signedProd.pad(128)
  val aligned = Mux(
    shift >= 0.S,
    (wide << shift.asUInt).pad(128),
    wide >> (-shift).asUInt
  )

  val acc     = RegInit(0.S(64.W))
  val ovf     = RegInit(false.B)
  val sumAcc  = acc.pad(129) + aligned.pad(129)
  val maxAcc  = ((BigInt(1) << 63) - 1).S(129.W)
  val minAcc  = (-(BigInt(1) << 63)).S(129.W)
  val overPos = sumAcc > maxAcc
  val overNeg = sumAcc < minAcc
  val satAcc  = Mux(overPos, maxAcc, Mux(overNeg, minAcc, sumAcc)).pad(64).asSInt

  when(io.start) {
    acc := 0.S
    ovf := false.B
  }.elsewhen(io.valid) {
    acc := satAcc
    ovf := ovf || overPos || overNeg || ScaleUnit.outSaturates(satAcc, io.outShift)
  }

  io.acc := acc
  io.ovf := ovf
  io.out := ScaleUnit.saturateOut(acc, io.outShift)
}

object ScaleUnit {

  /** Sign, 11-bit integer mantissa, and the power of two of that integer, for one FP16 word. */
  def decode(h: UInt): (Bool, UInt, SInt) = {
    val sign    = h(15)
    val exp     = h(14, 10)
    val frac    = h(9, 0)
    val normal  = exp =/= 0.U
    val mant    = Mux(normal, Cat(1.U(1.W), frac), Cat(0.U(1.W), frac))
    val expInt  = Mux(normal, exp.zext - 25.S, (-24).S(8.W))
    (sign, mant, expInt)
  }

  def saturateOut(acc: SInt, outShift: UInt): SInt = {
    val shifted = acc >> outShift
    val maxOut  = ((BigInt(1) << 31) - 1).S(64.W)
    val minOut  = (-(BigInt(1) << 31)).S(64.W)
    Mux(shifted > maxOut, maxOut, Mux(shifted < minOut, minOut, shifted)).pad(32).asSInt
  }

  def outSaturates(acc: SInt, outShift: UInt): Bool = {
    val shifted = acc >> outShift
    val maxOut  = ((BigInt(1) << 31) - 1).S(64.W)
    val minOut  = (-(BigInt(1) << 31)).S(64.W)
    shifted > maxOut || shifted < minOut
  }
}

/** T2 arithmetic of the Bonsai accelerator: [[SignTree]] then [[ScaleUnit]].
  *
  * One accepted block updates the accumulator after the tree latency. `start` clears the
  * accumulator, `OVF`, and the tree valids. LSB and `OUT_SHIFT` are the T3 reset values 40 and 16.
  *
  * @param mutant
  *   a known bug for negative tests ([[BonsaiEngine.mutants]])
  */
class BonsaiEngine(mutant: Option[String] = None) extends Module {
  require(mutant.forall(BonsaiEngine.mutants.contains), s"unknown mutant $mutant")
  val io = IO(new Bundle {
    val start    = Input(Bool())
    val valid    = Input(Bool())
    val mode     = Input(Bool())
    val acts     = Input(Vec(SignTree.lanes, SInt(8.W)))
    val bits     = Input(UInt(32.W))
    val scaleW   = Input(UInt(16.W))
    val scaleA   = Input(UInt(16.W))
    val lsb      = Input(UInt(6.W))
    val outShift = Input(UInt(6.W))
    val outValid = Output(Bool())
    val sum      = Output(SInt(17.W))
    val acc      = Output(SInt(64.W))
    val ovf      = Output(Bool())
    val out      = Output(SInt(32.W))
  })

  val tree = Module(new SignTree(mutant))
  tree.io.valid := io.valid && !io.start
  tree.io.mode  := io.mode
  tree.io.acts  := io.acts
  tree.io.bits  := io.bits

  val scaleW = ShiftRegister(io.scaleW, SignTree.latency)
  val scaleA = ShiftRegister(io.scaleA, SignTree.latency)
  val scale  = Module(new ScaleUnit)
  scale.io.start  := io.start
  scale.io.valid  := tree.io.outValid && !io.start
  scale.io.sum    := tree.io.sum
  scale.io.scaleW := scaleW
  scale.io.scaleA   := scaleA
  scale.io.lsb      := io.lsb
  scale.io.outShift := io.outShift

  // `acc` updates on the edge of `tree.outValid`; delay the handshake so a peek sees the new value.
  io.outValid := RegNext(tree.io.outValid && !io.start, false.B)
  io.sum      := RegNext(tree.io.sum)
  io.acc      := scale.io.acc
  io.ovf      := scale.io.ovf
  io.out      := scale.io.out
}

object BonsaiEngine {
  val DefaultLsb      = 40
  val DefaultOutShift = 16

  /** The mutants `BonsaiEngine` can be built with (negative tests only). */
  val mutants: Set[String] = Set("bonsai-lane31")
}
