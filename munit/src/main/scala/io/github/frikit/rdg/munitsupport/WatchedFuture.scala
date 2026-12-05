/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */

package io.github.frikit.rdg.munitsupport

import scala.concurrent.duration.Duration
import scala.concurrent.{CanAwait, ExecutionContext, Future}
import scala.util.Try

/**
 * A `Future` that behaves as `underlying` does, and whose `transform` and `transformWith`, so also every method built
 * on them, such as `map` and `flatMap`, give a watched `Future` as well, for `steps` derivations: `failed` is called
 * with the failure of each watched `Future`, before any code chained to it sees that failure.
 *
 * [[RdgSuite]] returns one as a test's body, to learn of a teardown that fails after the body passed: MUnit chains
 * the teardown to the body's `Future`, and tells no hook of the suite how it went. The outcome that MUnit sees is the
 * one it would see without the watching.
 */
private[munitsupport] final class WatchedFuture[T](underlying: Future[T], steps: Int, failed: Throwable => Unit)
    extends Future[T] {

  def onComplete[U](f: Try[T] => U)(implicit executor: ExecutionContext): Unit = underlying.onComplete(f)

  def isCompleted: Boolean = underlying.isCompleted

  def value: Option[Try[T]] = underlying.value

  def transform[S](f: Try[T] => Try[S])(implicit executor: ExecutionContext): Future[S] =
    WatchedFuture.watch(underlying.transform(f), steps, failed)

  def transformWith[S](f: Try[T] => Future[S])(implicit executor: ExecutionContext): Future[S] =
    WatchedFuture.watch(underlying.transformWith(f), steps, failed)

  def ready(atMost: Duration)(implicit permit: CanAwait): this.type = {
    underlying.ready(atMost)
    this
  }

  def result(atMost: Duration)(implicit permit: CanAwait): T = underlying.result(atMost)
}

private[munitsupport] object WatchedFuture {

  /** `future`, with `failed` called on its failure, and watched for `steps - 1` more derivations. */
  def watch[T](future: Future[T], steps: Int, failed: Throwable => Unit)(implicit
      executor: ExecutionContext
  ): Future[T] = {
    val seen = future.transform { attempt =>
      attempt.failed.foreach(failed)
      attempt
    }
    if (steps > 1) new WatchedFuture(seen, steps - 1, failed) else seen
  }
}
