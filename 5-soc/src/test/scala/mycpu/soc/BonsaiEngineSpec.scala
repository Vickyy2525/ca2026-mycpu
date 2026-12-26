// SPDX-License-Identifier: MIT
// MyCPU is freely redistributable under the MIT License. See the file
// "LICENSE" for information on usage and redistribution of this file.

package mycpu.soc

import chisel3._
import chisel3.simulator.scalatest.ChiselSim
import org.scalatest.flatspec.AnyFlatSpec

import scala.util.Random

/** T2: [[BonsaiEngine]] against a Scala model of the T1 block sum and the integer scale path.
  *
  * 100,000 random blocks in negate mode and in mask mode, then the ten named corners. The same
  * corners run on `bonsai-lane31`, which must disagree at least once.
  */
class BonsaiEngineSpec extends AnyFlatSpec with ChiselSim {
  private val seed    = 20261227
  private val nRandom = 100000
  private val lsb     = BonsaiEngine.DefaultLsb
  private val outShift = BonsaiEngine.DefaultOutShift

  "BonsaiEngine" should "match the Scala model on 100000 negate blocks, 100000 mask blocks, and 10 corners" in {
    println(s"seed $seed")
    info(s"seed $seed")
    simulate(new BonsaiEngine) { c =>
      val model = new BonsaiEngineModel(lsb, outShift)
      var mismatches = 0

      mismatches += runRandom(c, model, negate = true, nRandom)
      println(s"negate $nRandom")
      mismatches += runRandom(c, model, negate = false, nRandom)
      println(s"mask $nRandom")

      val corners = runCorners(c, model, expectPass = true)
      mismatches += corners
      println(s"corners 10")
      println(s"mismatches $mismatches")
      assert(mismatches == 0, s"$mismatches mismatches")
    }

    simulate(new BonsaiEngine(Some("bonsai-lane31"))) { c =>
      val model = new BonsaiEngineModel(lsb, outShift)
      val mismatches = runCorners(c, model, expectPass = false)
      assert(mismatches > 0, "bonsai-lane31 matched the model on every corner")
      println("mutant bonsai-lane31 killed")
      info("mutant bonsai-lane31 killed")
    }
  }

  private def runRandom(c: BonsaiEngine, model: BonsaiEngineModel, negate: Boolean, n: Int): Int = {
    start(c)
    model.reset()
    val rng = new Random(seed + (if (negate) 1 else 2))
    val pending = scala.collection.mutable.Queue.empty[Expect]
    var mismatches = 0
    var sent       = 0
    var idle       = 0
    while (sent < n || pending.nonEmpty) {
      if (sent < n) {
        val block = randomBlock(rng, negate)
        drive(c, block)
        pending.enqueue(model.step(block))
        sent += 1
        idle = 0
      } else {
        idleDrive(c)
        idle += 1
        assert(idle < 32, "pipeline did not drain")
      }
      c.clock.step()
      if (c.io.outValid.peek().litToBoolean) {
        val exp = pending.dequeue()
        mismatches += check(c, exp)
      }
    }
    mismatches
  }

  private def runCorners(c: BonsaiEngine, model: BonsaiEngineModel, expectPass: Boolean): Int = {
    var mismatches = 0
    for (corner <- corners) {
      start(c)
      model.reset()
      val pending = scala.collection.mutable.Queue.empty[Expect]
      var seen    = 0
      var idle    = 0
      var i       = 0
      while (seen < corner.blocks.size || pending.nonEmpty) {
        if (i < corner.blocks.size) {
          drive(c, corner.blocks(i))
          pending.enqueue(model.step(corner.blocks(i)))
          i += 1
          idle = 0
        } else {
          idleDrive(c)
          idle += 1
          assert(idle < 32, s"${corner.name}: pipeline did not drain")
        }
        c.clock.step()
        if (c.io.outValid.peek().litToBoolean) {
          val exp = pending.dequeue()
          val miss = check(c, exp)
          mismatches += miss
          seen += 1
          if (expectPass && miss == 0 && seen == corner.blocks.size) {
            println(s"${corner.name} PASS")
            info(s"${corner.name} PASS")
          }
        }
      }
      if (expectPass) {
        corner.extra.foreach { pred =>
          if (!pred(c, model)) {
            mismatches += 1
            println(s"${corner.name} FAIL extra")
          }
        }
      }
    }
    mismatches
  }

  private def start(c: BonsaiEngine): Unit = {
    idleDrive(c)
    c.io.lsb.poke(lsb.U)
    c.io.outShift.poke(outShift.U)
    c.io.start.poke(true.B)
    c.clock.step()
    c.io.start.poke(false.B)
    c.io.lsb.poke(lsb.U)
    c.io.outShift.poke(outShift.U)
    for (_ <- 0 until SignTree.latency + 3) c.clock.step()
  }

  private def drive(c: BonsaiEngine, b: Block): Unit = {
    c.io.start.poke(false.B)
    c.io.valid.poke(true.B)
    c.io.mode.poke(b.mask.B)
    c.io.bits.poke((b.bits.toLong & 0xffffffffL).U)
    c.io.scaleW.poke(b.scaleW.U)
    c.io.scaleA.poke(b.scaleA.U)
    for (i <- 0 until 32) c.io.acts(i).poke(b.acts(i).S)
  }

  private def idleDrive(c: BonsaiEngine): Unit = {
    c.io.start.poke(false.B)
    c.io.valid.poke(false.B)
  }

  private def check(c: BonsaiEngine, exp: Expect): Int = {
    val sum = peekS(c.io.sum, 17)
    val acc = peekS(c.io.acc, 64)
    val out = peekS(c.io.out, 32)
    val ovf = c.io.ovf.peek().litToBoolean
    if (sum != exp.sum || acc != exp.acc || out != exp.out || ovf != exp.ovf) {
      println(s"mismatch sum=$sum/${exp.sum} acc=$acc/${exp.acc} out=$out/${exp.out} ovf=$ovf/${exp.ovf}")
      1
    } else 0
  }

  private def peekS(x: SInt, w: Int): BigInt = {
    val u = x.peek().litValue
    if (u >= (BigInt(1) << (w - 1))) u - (BigInt(1) << w) else u
  }

  private def randomBlock(rng: Random, negate: Boolean): Block = {
    val acts = Array.fill(32)(rng.nextInt(256) - 128)
    val bits = rng.nextInt()
    Block(!negate, acts, bits, randomFp16(rng), randomFp16(rng))
  }

  private def randomFp16(rng: Random): Int = {
    val sign = rng.nextInt(2) << 15
    val exp  = rng.nextInt(31)
    val frac = rng.nextInt(1024)
    sign | (exp << 10) | frac
  }

  private def fill(act: Int, bits: Int, scaleW: Int = 0x3c00, scaleA: Int = 0x3c00, mask: Boolean = false): Block =
    Block(mask, Array.fill(32)(act), bits, scaleW, scaleA)

  private val bigPos = fill(127, 0xffffffff, scaleW = 0x7bff, scaleA = 0x7bff)
  private val bigNeg = fill(127, 0x00000000, scaleW = 0x7bff, scaleA = 0x7bff)
  private val cancel = fill(-128, 0xffffffff, scaleW = 0x7bff, scaleA = 0x7bff)
  private val outHi  = fill(127, 0xffffffff, scaleW = 0x4400, scaleA = 0x4400)
  private val outLo  = fill(127, 0x00000000, scaleW = 0x4400, scaleA = 0x4400)

  private val corners: Seq[Corner] = Seq(
    Corner("all-plus", Seq(fill(1, 0xffffffff))),
    Corner("all-minus", Seq(fill(1, 0x00000000))),
    Corner("127", Seq(fill(127, 0xffffffff))),
    Corner("-127", Seq(fill(-127, 0xffffffff))),
    Corner("-128", Seq(fill(-128, 0x00000000))),
    Corner("acc-pos-ovf", Seq(bigPos), extra = Seq((c, _) => c.io.ovf.peek().litToBoolean)),
    Corner("acc-neg-ovf", Seq(bigNeg), extra = Seq((c, _) => c.io.ovf.peek().litToBoolean)),
    Corner(
      "ovf-sticky-cancel",
      Seq(bigPos, cancel),
      extra = Seq((c, _) => c.io.ovf.peek().litToBoolean)
    ),
    Corner("out-pos-sat", Seq(outHi), extra = Seq((c, _) => peekS(c.io.out, 32) == ((BigInt(1) << 31) - 1))),
    Corner("out-neg-sat", Seq(outLo), extra = Seq((c, _) => peekS(c.io.out, 32) == -(BigInt(1) << 31)))
  )
}

case class Block(mask: Boolean, acts: Array[Int], bits: Int, scaleW: Int, scaleA: Int)
case class Expect(sum: BigInt, acc: BigInt, out: BigInt, ovf: Boolean)
private case class Corner(
    name: String,
    blocks: Seq[Block],
    extra: Seq[(BonsaiEngine, BonsaiEngineModel) => Boolean] = Seq.empty
)

/** Integer model of negate/mask sums and the ScaleUnit accumulator. */
class BonsaiEngineModel(lsb: Int, outShift: Int) {
  private val maxAcc = (BigInt(1) << 63) - 1
  private val minAcc = -(BigInt(1) << 63)
  private val maxOut = (BigInt(1) << 31) - 1
  private val minOut = -(BigInt(1) << 31)
  private var acc    = BigInt(0)
  private var ovf    = false

  def reset(): Unit = {
    acc = 0
    ovf = false
  }

  def step(b: Block): Expect = {
    val sum = blockSum(b)
    val term = align(sum, b.scaleW, b.scaleA)
    val raw  = acc + term
    if (raw > maxAcc) {
      acc = maxAcc
      ovf = true
    } else if (raw < minAcc) {
      acc = minAcc
      ovf = true
    } else acc = raw
    val shifted = acc >> outShift
    val out =
      if (shifted > maxOut) {
        ovf = true
        maxOut
      } else if (shifted < minOut) {
        ovf = true
        minOut
      } else shifted
    Expect(sum, acc, out, ovf)
  }

  private def blockSum(b: Block): BigInt = {
    var s = 0
    for (i <- 0 until 32) {
      val bit = ((b.bits >> i) & 1) == 1
      val a   = b.acts(i)
      if (b.mask) {
        if (bit) s += a
      } else s += (if (bit) a else -a)
    }
    BigInt(s)
  }

  private def align(sum: BigInt, scaleW: Int, scaleA: Int): BigInt = {
    val (signW, mantW, expW) = decode(scaleW)
    val (signA, mantA, expA) = decode(scaleA)
    val mag                  = BigInt(mantW) * mantA * sum.abs
    val signed               = if (((sum < 0) ^ (signW ^ signA)) && mag != 0) -mag else mag
    val shift                = expW + expA + lsb
    if (shift >= 0) signed << shift else signed >> -shift
  }

  private def decode(h: Int): (Boolean, Int, Int) = {
    val bits = h & 0xffff
    val sign = (bits & 0x8000) != 0
    val exp  = (bits >> 10) & 31
    val frac = bits & 1023
    if (exp != 0) (sign, 1024 + frac, exp - 25)
    else (sign, frac, -24)
  }
}
