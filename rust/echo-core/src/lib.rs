pub mod error;
pub mod models;
pub mod services;
pub mod state;

uniffi::setup_scaffolding!();

#[uniffi::export]
pub fn init_echo_logging() {
    #[cfg(target_os = "android")]
    {
        android_logger::init_once(
            android_logger::Config::default()
                .with_max_level(log::LevelFilter::Info)
                .with_tag("EchoRust"),
        );
    }
}
