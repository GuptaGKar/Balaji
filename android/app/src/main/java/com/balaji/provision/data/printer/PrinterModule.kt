package com.balaji.provision.data.printer

import android.content.Context
import com.balaji.provision.domain.label.LabelCommandEncoder
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object PrinterModule {

    @Provides
    @Singleton
    fun providePrinterTransport(@ApplicationContext context: Context): PrinterTransport =
        BluetoothSppTransport(context)

    @Provides
    @Singleton
    fun provideLabelPrinter(transport: PrinterTransport): LabelPrinter =
        BluetoothLabelPrinter(transport)

    @Provides
    @Singleton
    fun providePrinterScanner(@ApplicationContext context: Context): PrinterScanner =
        AndroidPrinterScanner(context)

    @Provides
    @Singleton
    fun provideLabelRasterizer(): LabelRasterizer = AndroidLabelRasterizer()

    @Provides
    @Singleton
    fun provideCommandEncoder(): LabelCommandEncoder = LabelCommandEncoder()

    @Provides
    @Singleton
    fun providePrinterSettingsStore(store: PrinterSettingsStore): PrinterSettingsRepository = store

    /** Barcode printing does file-free but blocking Bluetooth I/O; tests replace this. */
    @Provides
    @Singleton
    @Named("io")
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO
}
