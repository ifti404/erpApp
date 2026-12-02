package com.cashbook.android.di

import android.content.Context
import com.cashbook.android.data.CashbookRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun provideRepository(@ApplicationContext ctx: Context): CashbookRepository = CashbookRepository(ctx)
}
