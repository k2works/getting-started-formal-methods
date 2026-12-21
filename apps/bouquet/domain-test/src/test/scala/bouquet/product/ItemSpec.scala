package bouquet.product

import org.scalatest.funsuite.AnyFunSuite
import stainless.lang.{Left, Right}

class ItemSpec extends AnyFunSuite:

  test("BR-05: すべての属性が正しい単品は作れ、仕入先を 1 つ持つ") {
    val item = Item.from(BigInt(1), BigInt(5), BigInt(10), BigInt(2), BigInt(7))
    assert(item == Right(Item(
      ItemId(BigInt(1)),
      ShelfLifeDays(BigInt(5)),
      PurchaseUnit(BigInt(10)),
      LeadTimeDays(BigInt(2)),
      SupplierId(BigInt(7))
    )))
  }

  test("BR-04: 属性のどれか 1 つが不正なら単品は作れず、その理由が返る") {
    assert(Item.from(BigInt(1), BigInt(0), BigInt(10), BigInt(2), BigInt(7)) == Left(ProductError.NonPositiveShelfLife))
    assert(Item.from(
      BigInt(1),
      BigInt(5),
      BigInt(0),
      BigInt(2),
      BigInt(7)
    ) == Left(ProductError.NonPositivePurchaseUnit))
    assert(Item.from(BigInt(1), BigInt(5), BigInt(10), BigInt(-1), BigInt(7)) == Left(ProductError.NegativeLeadTime))
  }
