package com.xtri6.grimpipes.port;

import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;

import net.minecraft.network.FriendlyByteBuf;

/** How one value is written to and read from a packet. */
public interface StreamCodec<T> {
    void encode(FriendlyByteBuf buf, T value);

    T decode(FriendlyByteBuf buf);

    static <T> StreamCodec<T> of(BiConsumer<FriendlyByteBuf, T> writer, Function<FriendlyByteBuf, T> reader) {
        return new StreamCodec<>() {
            @Override
            public void encode(FriendlyByteBuf buf, T value) {
                writer.accept(buf, value);
            }

            @Override
            public T decode(FriendlyByteBuf buf) {
                return reader.apply(buf);
            }
        };
    }

    default <R> StreamCodec<R> map(Function<T, R> to, Function<R, T> from) {
        return of((b, v) -> encode(b, from.apply(v)), b -> to.apply(decode(b)));
    }

    default <R> StreamCodec<R> apply(Function<StreamCodec<T>, StreamCodec<R>> op) {
        return op.apply(this);
    }

    interface F3<A, B, C, R> {
        R make(A a, B b, C c);
    }

    interface F5<A, B, C, D, E, R> {
        R make(A a, B b, C c, D d, E e);
    }

    interface F6<A, B, C, D, E, F, R> {
        R make(A a, B b, C c, D d, E e, F f);
    }

    static <R, A, B> StreamCodec<R> composite(StreamCodec<A> ca, Function<R, A> ga, StreamCodec<B> cb, Function<R, B> gb,
                                              BiFunction<A, B, R> make) {
        return of((buf, v) -> {
            ca.encode(buf, ga.apply(v));
            cb.encode(buf, gb.apply(v));
        }, buf -> {
            A a = ca.decode(buf);
            return make.apply(a, cb.decode(buf));
        });
    }

    static <R, A, B, C> StreamCodec<R> composite(StreamCodec<A> ca, Function<R, A> ga, StreamCodec<B> cb, Function<R, B> gb,
                                                 StreamCodec<C> cc, Function<R, C> gc, F3<A, B, C, R> make) {
        return of((buf, v) -> {
            ca.encode(buf, ga.apply(v));
            cb.encode(buf, gb.apply(v));
            cc.encode(buf, gc.apply(v));
        }, buf -> {
            A a = ca.decode(buf);
            B b = cb.decode(buf);
            return make.make(a, b, cc.decode(buf));
        });
    }

    static <R, A, B, C, D, E> StreamCodec<R> composite(StreamCodec<A> ca, Function<R, A> ga, StreamCodec<B> cb, Function<R, B> gb,
                                                       StreamCodec<C> cc, Function<R, C> gc, StreamCodec<D> cd, Function<R, D> gd,
                                                       StreamCodec<E> ce, Function<R, E> ge, F5<A, B, C, D, E, R> make) {
        return of((buf, v) -> {
            ca.encode(buf, ga.apply(v));
            cb.encode(buf, gb.apply(v));
            cc.encode(buf, gc.apply(v));
            cd.encode(buf, gd.apply(v));
            ce.encode(buf, ge.apply(v));
        }, buf -> {
            A a = ca.decode(buf);
            B b = cb.decode(buf);
            C c = cc.decode(buf);
            D d = cd.decode(buf);
            return make.make(a, b, c, d, ce.decode(buf));
        });
    }

    static <R, A, B, C, D, E, F> StreamCodec<R> composite(StreamCodec<A> ca, Function<R, A> ga, StreamCodec<B> cb, Function<R, B> gb,
                                                          StreamCodec<C> cc, Function<R, C> gc, StreamCodec<D> cd, Function<R, D> gd,
                                                          StreamCodec<E> ce, Function<R, E> ge, StreamCodec<F> cf, Function<R, F> gf,
                                                          F6<A, B, C, D, E, F, R> make) {
        return of((buf, v) -> {
            ca.encode(buf, ga.apply(v));
            cb.encode(buf, gb.apply(v));
            cc.encode(buf, gc.apply(v));
            cd.encode(buf, gd.apply(v));
            ce.encode(buf, ge.apply(v));
            cf.encode(buf, gf.apply(v));
        }, buf -> {
            A a = ca.decode(buf);
            B b = cb.decode(buf);
            C c = cc.decode(buf);
            D d = cd.decode(buf);
            E e = ce.decode(buf);
            return make.make(a, b, c, d, e, cf.decode(buf));
        });
    }
}
